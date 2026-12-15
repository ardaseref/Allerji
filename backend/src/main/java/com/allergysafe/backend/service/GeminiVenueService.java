package com.allergysafe.backend.service;

import com.allergysafe.backend.dto.AnalyzeRequest;
import com.allergysafe.backend.dto.AnalyzeResponse;
import com.allergysafe.backend.dto.PlaceResult;
import com.allergysafe.backend.dto.VenueRecommendation;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Service
public class GeminiVenueService {
  private static final Logger log = LoggerFactory.getLogger(GeminiVenueService.class);
  private static final List<String> ALLOWED_RISK_LEVELS = List.of("Low", "Medium", "High");
  private static final List<String> FALLBACK_MODELS = List.of(
      "gemini-2.5-flash-lite",
      "gemini-2.5-flash",
      "gemini-2.5-pro"
  );
  private static final int FRONTEND_COOLDOWN_SECONDS = 12;
  private static final int MAX_VENUES = 8;

  private final ObjectMapper objectMapper;
  private final WebClient webClient;
  private final String apiKey;
  private final PlacesService placesService;

  public GeminiVenueService(
      ObjectMapper objectMapper,
      WebClient.Builder webClientBuilder,
      @Value("${app.gemini.api-key}") String apiKey,
      PlacesService placesService
  ) {
    this.objectMapper = objectMapper;
    this.webClient = webClientBuilder
        .baseUrl("https://generativelanguage.googleapis.com")
        .build();
    this.apiKey = apiKey;
    this.placesService = placesService;
  }

  public AnalyzeResponse analyze(AnalyzeRequest request) {
    if (apiKey == null || apiKey.isBlank()) {
      throw new IllegalStateException("Server is missing GEMINI_API_KEY");
    }

    List<PlaceResult> realPlaces = placesService.searchRestaurants(
        request.location(), request.language()
    );

    String prompt;
    boolean usingOsmPlaces = !realPlaces.isEmpty();

    if (usingOsmPlaces) {
      prompt = buildOsmRagPrompt(request.location(), request.selectedAllergies(), request.language(), realPlaces);
    } else {
      prompt = buildLegacyPrompt(request.location(), request.selectedAllergies(), request.language());
    }

    JsonNode responseNode = null;
    String modelUsed = "";
    List<Integer> attemptedStatuses = new ArrayList<>();

    for (String model : FALLBACK_MODELS) {
      String uri = "/v1beta/models/" + model + ":generateContent?key=" + apiKey;
      try {
        responseNode = webClient.post()
            .uri(uri)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(buildGeminiRequestBody(prompt))
            .retrieve()
            .bodyToMono(JsonNode.class)
            .timeout(Duration.ofSeconds(30))
            .block();
        modelUsed = model;
        break;
      } catch (WebClientResponseException ex) {
        int status = ex.getStatusCode().value();
        attemptedStatuses.add(status);
        log.warn("Gemini model {} returned HTTP {}: {}", model, status,
            ex.getResponseBodyAsString().substring(0, Math.min(200, ex.getResponseBodyAsString().length())));
        // Allow 400 (bad model name / invalid argument), 404, 429, and 5xx to try next model
        if (status == 400 || status == 404 || status == 429 || status >= 500) {
          continue;
        }
        // Any other client error (401, 403, etc.) is a real config problem — abort immediately
        throw new IllegalStateException("Gemini request failed with status " + status);
      } catch (Exception ex) {
        log.warn("Gemini model {} failed with exception: {}", model, ex.getMessage());
        // Continue to next model instead of aborting the entire chain
        attemptedStatuses.add(-1);
      }
    }

    if (responseNode == null) {
      if (!attemptedStatuses.isEmpty() && attemptedStatuses.stream().allMatch(s -> s == 429)) {
        throw new IllegalStateException("RATE_LIMIT: All fallback models are temporarily rate-limited.");
      }
      throw new IllegalStateException("Gemini request failed after trying fallback models.");
    }

    String rawText = responseNode.at("/candidates/0/content/parts/0/text").asText("");
    if (rawText.isBlank()) {
      throw new IllegalStateException("Gemini returned empty text");
    }

    if (usingOsmPlaces) {
      return parseOsmRagOutput(rawText, modelUsed, realPlaces);
    }
    return parseLegacyOutput(rawText, modelUsed);
  }

  private String buildOsmRagPrompt(String location, List<String> allergies,
                                   String language, List<PlaceResult> places) {
    String outputLanguage = "tr".equals(language) ? "Turkish" : "English";

    StringBuilder venueList = new StringBuilder();
    for (int i = 0; i < places.size(); i++) {
      PlaceResult p = places.get(i);
      String typeStr = p.types().isEmpty() ? "restaurant" : String.join(", ", p.types());
      venueList.append(String.format(
          Locale.US,
          "%d. \"%s\" | Address: \"%s\" | Type: %s | Coordinates: %.5f, %.5f%n",
          i,
          p.name(),
          p.address(),
          typeStr,
          p.lat(),
          p.lng()
      ));
      String tagSummary = buildPromptTagSummary(p.osmTags());
      if (!tagSummary.isBlank()) {
        venueList.append("   OSM tags: ").append(tagSummary).append("\n");
      }
    }

    return """
        You are an allergy-safety analyst for food venues.
        Location: %s
        User allergies/intolerances: %s
        Return values in: %s

        IMPORTANT CONTEXT:
        - Venues are from OpenStreetMap (free source), not paid review APIs.
        - You may not have customer review data.
        - Use venue type, cuisine, diet tags, and general food-safety knowledge to infer risk.
        - If data is limited, explicitly state assumptions.

        REAL OSM VENUES:
        %s

        Return ONLY strict JSON with this exact shape:
        {"analyses":[{"venueIndex":0,"riskLevel":"Low|Medium|High","aiAnalysis":"string","safetyInferenceSummary":"string","description":"string","safetyTips":["string","string"],"venueType":"string"}]}

        Rules:
        - venueIndex MUST match the number next to each venue above (0-based).
        - Provide an analysis for EVERY venue listed above.
        - riskLevel: Low = safer options likely available, Medium = mixed risk, High = significant cross-contact risk likely.
        - aiAnalysis: 1-2 concise sentences based on cuisine/type/tags and allergy context.
        - safetyInferenceSummary: 1-2 concise sentences with an educated guess using OSM tags and general best-practice assumptions.
        - description: 1 practical sentence for allergy-aware diners.
        - venueType: classify as "Restaurant", "Cafe", "Bakery", "Fast Food", etc.
        - safetyTips: 2-4 short actionable allergy tips specific to this venue.
        - Do not include markdown code fences.
        - Do not include extra fields.
        - Do not invent or modify venue names or addresses.
        """.formatted(location, String.join(", ", allergies), outputLanguage, venueList.toString());
  }

  private AnalyzeResponse parseOsmRagOutput(String rawText, String modelUsed, List<PlaceResult> places) {
    try {
      String cleaned = rawText.replace("```json", "").replace("```", "").trim();
      JsonNode parsed = objectMapper.readTree(cleaned);
      JsonNode analysesNode = parsed.path("analyses");
      if (!analysesNode.isArray()) {
        throw new IllegalStateException("Gemini response does not include an analyses array");
      }

      List<VenueRecommendation> results = new ArrayList<>();

      for (JsonNode analysis : analysesNode) {
        int venueIndex = analysis.path("venueIndex").asInt(-1);
        if (venueIndex < 0 || venueIndex >= places.size()) {
          continue;
        }
        if (results.size() >= MAX_VENUES) {
          break;
        }

        PlaceResult place = places.get(venueIndex);

        String aiAnalysis = safeText(analysis.path("aiAnalysis").asText(""));
        String riskLevel = normalizeRiskLevel(analysis.path("riskLevel").asText(""));
        String description = safeText(analysis.path("description").asText(""));
        String safetyInferenceSummary = safeText(analysis.path("safetyInferenceSummary").asText(""));
        String venueType = safeText(analysis.path("venueType").asText(""));
        List<String> safetyTips = readSafetyTips(analysis.path("safetyTips"));

        if (riskLevel.isBlank()) {
          riskLevel = "Medium";
        }
        if (aiAnalysis.isBlank()) {
          aiAnalysis = "AI analysis not available for this venue.";
        }
        if (description.isBlank()) {
          description = "Ask staff how they prevent allergen cross-contact before ordering.";
        }
        if (safetyInferenceSummary.isBlank()) {
          safetyInferenceSummary = "Inference based on venue type and available OpenStreetMap tags.";
        }
        if (venueType.isBlank()) {
          venueType = inferVenueType(place);
        }

        String district = extractDistrict(place.address());
        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.mapsUrl().isBlank() ? buildOsmSearchUrl(mapsQuery) : place.mapsUrl();
        String venueKey = buildVenueKey(place.name(), place.address());

        results.add(new VenueRecommendation(
            place.name(),
            venueType,
            aiAnalysis,
            riskLevel,
            safetyInferenceSummary,
            place.address(),
            district,
            mapsQuery,
            mapsUrl,
            description,
            safetyTips,
            venueKey,
            false,
            place.placeId(),
            place.lat(),
            place.lng(),
            0.0,
            0
        ));
      }

      for (int i = 0; i < places.size() && results.size() < MAX_VENUES; i++) {
        PlaceResult place = places.get(i);
        String venueKey = buildVenueKey(place.name(), place.address());
        boolean alreadyIncluded = results.stream().anyMatch(r -> r.venueKey().equals(venueKey));
        if (alreadyIncluded) {
          continue;
        }

        String district = extractDistrict(place.address());
        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.mapsUrl().isBlank() ? buildOsmSearchUrl(mapsQuery) : place.mapsUrl();

        results.add(new VenueRecommendation(
            place.name(),
            inferVenueType(place),
            "AI allergy analysis is pending for this venue.",
            "Medium",
            "Inference unavailable. Use cautious ordering and ask staff for allergen controls.",
            place.address(),
            district,
            mapsQuery,
            mapsUrl,
            "Confirm allergen handling practices directly with staff before ordering.",
            List.of("Ask about cross-contact controls", "Request ingredient confirmation before serving"),
            venueKey,
            false,
            place.placeId(),
            place.lat(),
            place.lng(),
            0.0,
            0
        ));
      }

      boolean fallbackUsed = !FALLBACK_MODELS.isEmpty() && !modelUsed.equals(FALLBACK_MODELS.get(0));
      String limitationNote = "Venues sourced from OpenStreetMap (Nominatim + Overpass). Allergy inference generated by AI ("
          + modelUsed + ").";
      return new AnalyzeResponse(results, modelUsed, fallbackUsed,
          FRONTEND_COOLDOWN_SECONDS, limitationNote, places.size());

    } catch (Exception ex) {
      List<VenueRecommendation> fallbackResults = new ArrayList<>();
      for (PlaceResult place : places) {
        if (fallbackResults.size() >= MAX_VENUES) {
          break;
        }

        String district = extractDistrict(place.address());
        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.mapsUrl().isBlank() ? buildOsmSearchUrl(mapsQuery) : place.mapsUrl();
        String venueKey = buildVenueKey(place.name(), place.address());

        fallbackResults.add(new VenueRecommendation(
            place.name(),
            inferVenueType(place),
            "AI allergy analysis could not be generated. Please ask staff about allergen handling.",
            "Medium",
            "Inference unavailable due to parsing error.",
            place.address(),
            district,
            mapsQuery,
            mapsUrl,
            "OSM-verified venue. Validate ingredients and preparation steps directly.",
            List.of("Ask for ingredient list", "Tell staff your allergy before ordering"),
            venueKey,
            false,
            place.placeId(),
            place.lat(),
            place.lng(),
            0.0,
            0
        ));
      }

      return new AnalyzeResponse(fallbackResults, modelUsed, false,
          FRONTEND_COOLDOWN_SECONDS,
          "Venues verified via OpenStreetMap. AI analysis unavailable - ask staff about allergies.",
          places.size());
    }
  }

  private String buildLegacyPrompt(String location, List<String> allergies, String language) {
    String outputLanguage = "tr".equals(language) ? "Turkish" : "English";
    return """
        You are an allergy-safe venue finder assistant.
        Location: %s
        Selected allergies/intolerances: %s
        Return values in: %s

        If you are uncertain about real, verifiable venues in this location, return an empty venues list.

        Return ONLY strict JSON with this exact shape:
        {"venues":[{"venueName":"string","venueType":"string","aiAnalysis":"string","riskLevel":"Low|Medium|High","safetyInferenceSummary":"string","address":"string","district":"string","mapsQuery":"string","description":"string","safetyTips":["string","string"]}]}

        Rules:
        - Maximum %d venues.
        - Return only real, existing venues in the exact requested location.
        - If you cannot verify venue reality, return: {"venues":[]}
        - aiAnalysis should briefly explain allergy safety concerns.
        - safetyInferenceSummary should clarify assumptions and confidence.
        - mapsQuery should be suitable for OpenStreetMap search.
        - safetyTips should include 2-4 short actionable tips.
        - Do not include markdown code fences.
        - Do not include extra fields.
        """.formatted(location, String.join(", ", allergies), outputLanguage, MAX_VENUES);
  }

  private AnalyzeResponse parseLegacyOutput(String rawText, String modelUsed) {
    try {
      String cleaned = rawText.replace("```json", "").replace("```", "").trim();
      JsonNode parsed = objectMapper.readTree(cleaned);
      JsonNode venuesNode = parsed.path("venues");
      if (!venuesNode.isArray()) {
        throw new IllegalStateException("Gemini response does not include a venues array");
      }

      List<VenueRecommendation> sanitized = new ArrayList<>();
      for (JsonNode venue : venuesNode) {
        if (sanitized.size() >= MAX_VENUES) {
          break;
        }

        String venueName = safeText(venue.path("venueName").asText(""));
        String venueType = safeText(venue.path("venueType").asText(""));
        String aiAnalysis = safeText(venue.path("aiAnalysis").asText(""));
        String riskLevel = normalizeRiskLevel(venue.path("riskLevel").asText(""));
        String safetyInferenceSummary = safeText(venue.path("safetyInferenceSummary")
            .asText("Inference based on limited publicly available context."));
        String address = safeText(venue.path("address").asText(""));
        String district = safeText(venue.path("district").asText(""));
        String mapsQuery = safeText(venue.path("mapsQuery").asText(""));
        String description = safeText(venue.path("description").asText(""));
        List<String> safetyTips = readSafetyTips(venue.path("safetyTips"));

        if (venueName.isBlank() || venueType.isBlank() || aiAnalysis.isBlank() || riskLevel.isBlank()
            || address.isBlank() || district.isBlank() || mapsQuery.isBlank() || description.isBlank()) {
          continue;
        }

        String mapsUrl = buildOsmSearchUrl(mapsQuery);
        String venueKey = buildVenueKey(venueName, address);

        sanitized.add(new VenueRecommendation(
            venueName,
            venueType,
            aiAnalysis,
            riskLevel,
            safetyInferenceSummary,
            address,
            district,
            mapsQuery,
            mapsUrl,
            description,
            safetyTips,
            venueKey,
            false,
            "",
            0.0,
            0.0,
            0.0,
            0
        ));
      }

      boolean fallbackUsed = !FALLBACK_MODELS.isEmpty() && !modelUsed.equals(FALLBACK_MODELS.get(0));
      String limitationNote = "Fallback mode used. Verify each venue manually in OpenStreetMap.";
      return new AnalyzeResponse(sanitized, modelUsed, fallbackUsed,
          FRONTEND_COOLDOWN_SECONDS, limitationNote, sanitized.size());

    } catch (Exception ex) {
      if (rawText != null && (rawText.toLowerCase().contains("venues\": []")
          || rawText.toLowerCase().contains("venues\":[]}"))) {
        return new AnalyzeResponse(new ArrayList<>(), modelUsed, false,
            FRONTEND_COOLDOWN_SECONDS,
            "No suitable venues found for the given constraints.",
            0);
      }

      return new AnalyzeResponse(new ArrayList<>(), modelUsed, false,
          FRONTEND_COOLDOWN_SECONDS,
          "Gemini failed to generate compatible JSON.",
          0);
    }
  }

  private JsonNode buildGeminiRequestBody(String prompt) {
    String requestJson = """
        {
          "contents": [
            {
              "role": "user",
              "parts": [{"text": %s}]
            }
          ],
          "generationConfig": {
            "temperature": 0.2,
            "responseMimeType": "application/json"
          }
        }
        """.formatted(toJsonString(prompt));
    try {
      return objectMapper.readTree(requestJson);
    } catch (Exception ex) {
      throw new IllegalStateException("Failed to build Gemini request payload");
    }
  }

  private String buildPromptTagSummary(Map<String, String> tags) {
    if (tags == null || tags.isEmpty()) {
      return "";
    }

    List<String> preferredKeys = List.of(
        "amenity",
        "shop",
        "cuisine",
        "diet:gluten_free",
        "diet:vegan",
        "diet:vegetarian",
        "diet:dairy_free",
        "diet:nut_free",
        "opening_hours",
        "description"
    );

    List<String> parts = new ArrayList<>();
    for (String key : preferredKeys) {
      String value = tags.getOrDefault(key, "").trim();
      if (!value.isBlank()) {
        parts.add(key + "=" + value);
      }
    }

    if (parts.isEmpty()) {
      tags.entrySet().stream()
          .filter(e -> e.getValue() != null && !e.getValue().isBlank())
          .limit(6)
          .forEach(e -> parts.add(e.getKey() + "=" + e.getValue()));
    }

    return String.join("; ", parts);
  }

  private String inferVenueType(PlaceResult place) {
    if (place.types() != null && !place.types().isEmpty()) {
      return place.types().get(0);
    }
    return "Restaurant";
  }

  private String buildOsmSearchUrl(String query) {
    return "https://www.openstreetmap.org/search?query="
        + URLEncoder.encode(query, StandardCharsets.UTF_8);
  }

  private String normalizeRiskLevel(String rawRiskLevel) {
    String normalized = safeText(rawRiskLevel).toLowerCase(Locale.ROOT);
    if (normalized.isBlank()) {
      return "";
    }
    String candidate = normalized.substring(0, 1).toUpperCase(Locale.ROOT) + normalized.substring(1);
    return ALLOWED_RISK_LEVELS.contains(candidate) ? candidate : "";
  }

  private String safeText(String raw) {
    String value = raw == null ? "" : raw.trim();
    return value.length() > 500 ? value.substring(0, 500).trim() : value;
  }

  private List<String> readSafetyTips(JsonNode safetyTipsNode) {
    List<String> tips = new ArrayList<>();
    if (!safetyTipsNode.isArray()) {
      return tips;
    }
    for (JsonNode tip : safetyTipsNode) {
      if (tips.size() >= 4) {
        break;
      }
      String text = safeText(tip.asText(""));
      if (!text.isBlank()) {
        tips.add(text);
      }
    }
    return tips;
  }

  private String buildVenueKey(String venueName, String address) {
    return (venueName.trim().toLowerCase(Locale.ROOT) + "|" + address.trim().toLowerCase(Locale.ROOT))
        .replaceAll("[^a-z0-9|]+", "-");
  }

  private String extractDistrict(String address) {
    if (address == null || address.isBlank()) {
      return "";
    }
    String[] parts = address.split(",");
    if (parts.length >= 2) {
      return parts[parts.length - 2].trim();
    }
    return parts[0].trim();
  }

  private String toJsonString(String value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception ex) {
      throw new IllegalStateException("Failed to encode prompt");
    }
  }
}
