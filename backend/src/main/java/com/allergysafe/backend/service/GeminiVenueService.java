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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Service
public class GeminiVenueService {
  private static final List<String> ALLOWED_RISK_LEVELS = List.of("Low", "Medium", "High");
  private static final List<String> FALLBACK_MODELS = List.of(
      "gemini-flash-lite-latest",
      "gemini-flash-latest",
      "gemini-2.0-flash-001",
      "gemini-2.0-flash-lite-001"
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

    // === PHASE 1: Get REAL venues from OpenStreetMap (Nominatim + Overpass) ===
    List<PlaceResult> realPlaces = placesService.searchRestaurants(
        request.location(), request.language()
    );

    String prompt;
    boolean usingPlaces = !realPlaces.isEmpty();

    if (usingPlaces) {
      // RAG mode: feed real OSM venues to Gemini for allergy analysis only
      prompt = buildRagPrompt(request.location(), request.selectedAllergies(),
          request.language(), realPlaces);
    } else {
      // Fallback: OSM returned no results (rare) — ask Gemini to generate venues
      prompt = buildLegacyPrompt(request.location(), request.selectedAllergies(), request.language());
    }

    // === PHASE 2: Get allergy analysis from Gemini ===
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
        attemptedStatuses.add(ex.getStatusCode().value());
        int status = ex.getStatusCode().value();
        if (status != 404 && status != 429 && status < 500) {
          throw new IllegalStateException("Gemini request failed with status " + status);
        }
      } catch (Exception ex) {
        throw new IllegalStateException("Gemini request failed");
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

    // === PHASE 3: Merge results ===
    if (usingPlaces) {
      return parseRagOutput(rawText, modelUsed, realPlaces);
    } else {
      return parseLegacyOutput(rawText, modelUsed);
    }
  }

  // ====================================================================
  // RAG PROMPT: Real venues + allergy analysis only
  // ====================================================================
  private String buildRagPrompt(String location, List<String> allergies,
                                 String language, List<PlaceResult> places) {
    String outputLanguage = "tr".equals(language) ? "Turkish" : "English";

    StringBuilder venueList = new StringBuilder();
    for (int i = 0; i < places.size(); i++) {
      PlaceResult p = places.get(i);
      String typeStr = p.types().isEmpty() ? "restaurant" : String.join(", ", p.types().subList(0, Math.min(3, p.types().size())));
      venueList.append(String.format(
          "%d. \"%s\" at \"%s\" (types: %s, rating: %.1f)\n",
          i, p.name(), p.address(), typeStr, p.rating()
      ));
    }

    return """
        You are an allergy-safety analyst for restaurants.
        Location: %s
        User's allergies/intolerances: %s
        Return values in: %s

        Below are REAL, VERIFIED restaurants found near the location.
        DO NOT change the venue names or addresses — they are real data from OpenStreetMap.

        REAL VENUES:
        %s
        For EACH venue above, provide an allergy-safety analysis.
        Return ONLY strict JSON with this exact shape:
        {"analyses":[{"venueIndex":0,"riskLevel":"Low|Medium|High","aiAnalysis":"string","description":"string","safetyTips":["string","string"],"venueType":"string"}]}

        Rules:
        - venueIndex MUST match the number next to each venue above (0-based).
        - Provide an analysis for EVERY venue listed above.
        - riskLevel: Low = safe options available, Medium = some risk, High = significant risk.
        - aiAnalysis: 1-2 sentences explaining why this venue is safer or riskier for the selected allergies.
        - description: 1 sentence practical summary for allergy sufferers.
        - venueType: classify as "Restaurant", "Cafe", "Bakery", "Fast Food", etc.
        - safetyTips: 2-4 short actionable allergy tips specific to this venue type.
        - Do not include markdown code fences.
        - Do not include extra fields.
        - Do not invent or modify venue names or addresses.
        """.formatted(location, String.join(", ", allergies), outputLanguage, venueList.toString());
  }

  // ====================================================================
  // RAG OUTPUT PARSER: Merge Gemini analysis with Google Places data
  // ====================================================================
  private AnalyzeResponse parseRagOutput(String rawText, String modelUsed, List<PlaceResult> places) {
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
        if (venueIndex < 0 || venueIndex >= places.size()) continue;
        if (results.size() >= MAX_VENUES) break;

        PlaceResult place = places.get(venueIndex);

        String aiAnalysis = safeText(analysis.path("aiAnalysis").asText(""));
        String riskLevel = normalizeRiskLevel(analysis.path("riskLevel").asText(""));
        String description = safeText(analysis.path("description").asText(""));
        String venueType = safeText(analysis.path("venueType").asText("Restaurant"));
        List<String> safetyTips = readSafetyTips(analysis.path("safetyTips"));

        if (riskLevel.isBlank()) riskLevel = "Medium";
        if (aiAnalysis.isBlank()) aiAnalysis = "AI analysis not available for this venue.";

        // Extract district from address (rough: last comma-separated segment before country)
        String district = extractDistrict(place.address());

        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.googleMapsUrl().isBlank()
            ? "https://www.google.com/maps/search/?api=1&query=" +
              URLEncoder.encode(mapsQuery, StandardCharsets.UTF_8)
            : place.googleMapsUrl();
        String venueKey = buildVenueKey(place.name(), place.address());

        results.add(new VenueRecommendation(
            place.name(),
            venueType,
            aiAnalysis,
            riskLevel,
            place.address(),
            district,
            mapsQuery,
            mapsUrl,
            description,
            safetyTips,
            venueKey,
            false,
            place.placeId(),
            place.googleMapsUrl(),
            place.lat(),
            place.lng(),
            place.rating(),
            place.userRatingCount()
        ));
      }

      // If Gemini didn't return analyses for some venues, add them with default analysis
      for (int i = 0; i < places.size() && results.size() < MAX_VENUES; i++) {
        PlaceResult place = places.get(i);
        String venueKey = buildVenueKey(place.name(), place.address());
        boolean alreadyIncluded = results.stream().anyMatch(r -> r.venueKey().equals(venueKey));
        if (alreadyIncluded) continue;

        String district = extractDistrict(place.address());
        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.googleMapsUrl().isBlank()
            ? "https://www.google.com/maps/search/?api=1&query=" +
              URLEncoder.encode(mapsQuery, StandardCharsets.UTF_8)
            : place.googleMapsUrl();

        results.add(new VenueRecommendation(
            place.name(), "Restaurant",
            "AI allergy analysis pending for this venue.",
            "Medium", place.address(), district, mapsQuery, mapsUrl,
            "Visit the venue and ask staff about allergy accommodations.",
            List.of("Ask about allergen-free options", "Inform staff about your allergies"),
            venueKey, false,
            place.placeId(), place.googleMapsUrl(), place.lat(), place.lng(),
            place.rating(), place.userRatingCount()
        ));
      }

      boolean fallbackUsed = !FALLBACK_MODELS.isEmpty() && !modelUsed.equals(FALLBACK_MODELS.get(0));
      String limitationNote = "Venues verified via OpenStreetMap. Allergy analysis by AI (" + modelUsed + ").";
      return new AnalyzeResponse(results, modelUsed, fallbackUsed,
          FRONTEND_COOLDOWN_SECONDS, limitationNote, places.size());

    } catch (Exception ex) {
      // If parsing fails, still return places with default analysis
      List<VenueRecommendation> fallbackResults = new ArrayList<>();
      for (PlaceResult place : places) {
        if (fallbackResults.size() >= MAX_VENUES) break;
        String district = extractDistrict(place.address());
        String mapsQuery = place.name() + " " + place.address();
        String mapsUrl = place.googleMapsUrl().isBlank()
            ? "https://www.google.com/maps/search/?api=1&query=" +
              URLEncoder.encode(mapsQuery, StandardCharsets.UTF_8)
            : place.googleMapsUrl();
        String venueKey = buildVenueKey(place.name(), place.address());

        fallbackResults.add(new VenueRecommendation(
            place.name(), "Restaurant",
            "AI allergy analysis could not be generated. Please ask staff about allergens.",
            "Medium", place.address(), district, mapsQuery, mapsUrl,
            "Verified venue from OpenStreetMap. Ask staff about allergy accommodations.",
            List.of("Ask staff about allergen-free menu items", "Inform your server about your allergies"),
            venueKey, false,
            place.placeId(), place.googleMapsUrl(), place.lat(), place.lng(),
            place.rating(), place.userRatingCount()
        ));
      }
      return new AnalyzeResponse(fallbackResults, modelUsed, false,
          FRONTEND_COOLDOWN_SECONDS,
          "Venues verified via OpenStreetMap. AI analysis unavailable — ask staff about allergies.",
          places.size());
    }
  }

  // ====================================================================
  // LEGACY MODE: Used when Google Places API is not configured
  // ====================================================================
  private String buildLegacyPrompt(String location, List<String> allergies, String language) {
    String outputLanguage = "tr".equals(language) ? "Turkish" : "English";
    return """
        You are an allergy-safe venue finder assistant.
        Location: %s
        Selected allergies/intolerances: %s
        Return values in: %s
        Return ONLY strict JSON with this exact shape:
        {"venues":[{"venueName":"string","venueType":"string","aiAnalysis":"string","riskLevel":"Low|Medium|High","address":"string","district":"string","mapsQuery":"string","description":"string","safetyTips":["string","string"]}]}
        Rules:
        - Maximum %d venues.
        - CRITICAL: You MUST ONLY return real, existing, verifiable venues in the exact location requested. DO NOT invent or hallucinate venue names.
        - CRITICAL: The address and district MUST perfectly match the real-world location of the venue.
        - If you cannot find any real venues matching ALL constraints, return: {"venues":[]}
        - aiAnalysis should explain briefly why the venue may be safer for the selected allergies.
        - description should be concise and practical for users with allergies.
        - mapsQuery should be a clean search query with venue name + district + city.
        - safetyTips should include 2-4 short actionable allergy tips.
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
        if (sanitized.size() >= MAX_VENUES) break;

        String venueName = safeText(venue.path("venueName").asText(""));
        String venueType = safeText(venue.path("venueType").asText(""));
        String aiAnalysis = safeText(venue.path("aiAnalysis").asText(""));
        String riskLevel = normalizeRiskLevel(venue.path("riskLevel").asText(""));
        String address = safeText(venue.path("address").asText(""));
        String district = safeText(venue.path("district").asText(""));
        String mapsQuery = safeText(venue.path("mapsQuery").asText(""));
        String description = safeText(venue.path("description").asText(""));
        List<String> safetyTips = readSafetyTips(venue.path("safetyTips"));

        if (venueName.isBlank() || venueType.isBlank() || aiAnalysis.isBlank() || riskLevel.isBlank()
            || address.isBlank() || district.isBlank() || mapsQuery.isBlank() || description.isBlank()) {
          continue;
        }
        String mapsUrl = "https://www.google.com/maps/search/?api=1&query=" +
            URLEncoder.encode(mapsQuery, StandardCharsets.UTF_8);
        String venueKey = buildVenueKey(venueName, address);
        sanitized.add(new VenueRecommendation(
            venueName, venueType, aiAnalysis, riskLevel, address, district,
            mapsQuery, mapsUrl, description, safetyTips, venueKey, false,
            "", "", 0.0, 0.0, 0.0, 0
        ));
      }
      boolean fallbackUsed = !FALLBACK_MODELS.isEmpty() && !modelUsed.equals(FALLBACK_MODELS.get(0));
      String limitationNote = "⚠ Venues generated by AI — verify on Google Maps. Free-tier limits may apply.";
      return new AnalyzeResponse(sanitized, modelUsed, fallbackUsed,
          FRONTEND_COOLDOWN_SECONDS, limitationNote, sanitized.size());

    } catch (Exception ex) {
      if (rawText != null && (rawText.toLowerCase().contains("venues\": []") || rawText.toLowerCase().contains("venues\":[]}") )) {
        return new AnalyzeResponse(new ArrayList<>(), modelUsed, false,
            FRONTEND_COOLDOWN_SECONDS, "No suitable venues found for the given constraints.", 0);
      }
      return new AnalyzeResponse(new ArrayList<>(), modelUsed, false,
          FRONTEND_COOLDOWN_SECONDS, "Gemini failed to generate compatible JSON.", 0);
    }
  }

  // ====================================================================
  // SHARED UTILITIES
  // ====================================================================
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

  private String normalizeRiskLevel(String rawRiskLevel) {
    String normalized = safeText(rawRiskLevel).toLowerCase(Locale.ROOT);
    if (normalized.isBlank()) return "";
    String candidate = normalized.substring(0, 1).toUpperCase(Locale.ROOT) + normalized.substring(1);
    return ALLOWED_RISK_LEVELS.contains(candidate) ? candidate : "";
  }

  private String safeText(String raw) {
    String value = raw == null ? "" : raw.trim();
    return value.length() > 500 ? value.substring(0, 500).trim() : value;
  }

  private List<String> readSafetyTips(JsonNode safetyTipsNode) {
    List<String> tips = new ArrayList<>();
    if (!safetyTipsNode.isArray()) return tips;
    for (JsonNode tip : safetyTipsNode) {
      if (tips.size() >= 4) break;
      String text = safeText(tip.asText(""));
      if (!text.isBlank()) tips.add(text);
    }
    return tips;
  }

  private String buildVenueKey(String venueName, String address) {
    return (venueName.trim().toLowerCase() + "|" + address.trim().toLowerCase())
        .replaceAll("[^a-z0-9|]+", "-");
  }

  private String extractDistrict(String address) {
    if (address == null || address.isBlank()) return "";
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
