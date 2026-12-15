
package com.allergysafe.backend.service;

import com.allergysafe.backend.dto.PlaceResult;
import com.allergysafe.backend.dto.VenueDetails;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Free venue discovery service based only on OpenStreetMap:
 * - Nominatim for geocoding/reverse geocoding and fail-safe search fallback
 * - Overpass for richer nearby venue data and tags
 */
@Service
public class PlacesService {

  private static final Logger log = LoggerFactory.getLogger(PlacesService.class);

  private static final String USER_AGENT = "Allerji/1.0 (OSM free-data usage)";
  private static final List<String> OVERPASS_ENDPOINTS = List.of(
      "https://overpass-api.de/api/interpreter",
      "https://overpass.openstreetmap.fr/api/interpreter",
      "https://overpass.kumi.systems/api/interpreter"
  );

  private static final int SEARCH_RADIUS_METERS = 1800;
  private static final int SECONDARY_RADIUS_METERS = 900;
  private static final int MAX_RESULTS = 12;
  private static final Duration OVERPASS_HTTP_TIMEOUT = Duration.ofSeconds(35);

  private static final Set<String> EXACT_TAG_KEYS = Set.of(
      "name",
      "amenity",
      "shop",
      "cuisine",
      "description",
      "opening_hours",
      "website",
      "phone",
      "email",
      "menu",
      "takeaway",
      "delivery",
      "wheelchair",
      "outdoor_seating",
      "internet_access",
      "smoking"
  );

  private static final List<String> TAG_PREFIXES = List.of(
      "diet:",
      "addr:",
      "contact:",
      "payment:",
      "opening_hours:",
      "wheelchair:"
  );

  private final WebClient httpClient;

  public PlacesService(WebClient.Builder webClientBuilder) {
    this.httpClient = webClientBuilder.build();
  }

  public boolean isAvailable() {
    return true;
  }

  /**
   * Find nearby food venues using OSM. This method is resilient by design:
   * 1) Geocode location (Nominatim)
   * 2) Overpass node-focused query (fast)
   * 3) Overpass way/relation query (only if needed)
   * 4) Nominatim text-search fallback if Overpass is degraded
   */
  public List<PlaceResult> searchRestaurants(String location, String languageCode) {
    if (location == null || location.isBlank()) {
      return List.of();
    }

    Optional<GeoPoint> geocoded = geocodeLocation(location, languageCode);
    if (geocoded.isEmpty()) {
      log.warn("Nominatim geocoding returned no coordinates for location={}", location);
      return searchRestaurantsViaNominatimFallback(location, languageCode);
    }

    GeoPoint point = geocoded.get();
    List<PlaceResult> aggregated = new ArrayList<>();

    JsonNode primary = executeOverpassQuery(buildPrimarySearchQuery(point.lat(), point.lng()));
    if (primary != null) {
      aggregated.addAll(parseSearchResponse(primary, point.displayName()));
    }

    if (aggregated.size() < MAX_RESULTS) {
      JsonNode secondary = executeOverpassQuery(buildSecondarySearchQuery(point.lat(), point.lng()));
      if (secondary != null) {
        aggregated = mergePlaceResults(aggregated, parseSearchResponse(secondary, point.displayName()));
      }
    }

    if (!aggregated.isEmpty()) {
      return aggregated.stream().limit(MAX_RESULTS).toList();
    }

    log.warn("Overpass returned no usable venues for location={}, using Nominatim fallback", location);
    return searchRestaurantsViaNominatimFallback(location, languageCode);
  }

  /**
   * Fetch dashboard detail data for a specific OSM element id (type:id, ex: node:123).
   */
  public VenueDetails getPlaceDetails(String placeId, String languageCode) {
    OsmRef ref = parsePlaceId(placeId);

    JsonNode overpass = executeOverpassQuery(buildDetailQuery(ref));
    if (overpass != null && overpass.path("elements").isArray() && !overpass.path("elements").isEmpty()) {
      JsonNode element = overpass.path("elements").get(0);
      return toVenueDetailsFromOverpass(placeId, languageCode, element);
    }

    return getPlaceDetailsViaNominatimLookup(placeId, languageCode, ref)
        .orElseThrow(() -> new IllegalStateException("Venue details were not found in OpenStreetMap."));
  }

  private Optional<GeoPoint> geocodeLocation(String location, String languageCode) {
    try {
      JsonNode response = httpClient.get()
          .uri(uriBuilder -> uriBuilder
              .scheme("https")
              .host("nominatim.openstreetmap.org")
              .path("/search")
              .queryParam("q", location)
              .queryParam("format", "jsonv2")
              .queryParam("limit", 1)
              .queryParam("addressdetails", 1)
              .build())
          .header("User-Agent", USER_AGENT)
          .header("Accept-Language", sanitizeLanguage(languageCode))
          .accept(MediaType.APPLICATION_JSON)
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(12))
          .block();

      if (response == null || !response.isArray() || response.isEmpty()) {
        return Optional.empty();
      }

      JsonNode first = response.get(0);
      double lat = parseDouble(first.path("lat").asText("0"));
      double lng = parseDouble(first.path("lon").asText("0"));
      String displayName = first.path("display_name").asText("");

      if (lat == 0 && lng == 0) {
        return Optional.empty();
      }

      return Optional.of(new GeoPoint(lat, lng, displayName));
    } catch (Exception ex) {
      log.warn("Nominatim geocoding failed: {}", ex.getMessage());
      return Optional.empty();
    }
  }

  private Optional<String> reverseGeocode(double lat, double lng, String languageCode) {
    try {
      JsonNode response = httpClient.get()
          .uri(uriBuilder -> uriBuilder
              .scheme("https")
              .host("nominatim.openstreetmap.org")
              .path("/reverse")
              .queryParam("lat", lat)
              .queryParam("lon", lng)
              .queryParam("format", "jsonv2")
              .queryParam("addressdetails", 1)
              .build())
          .header("User-Agent", USER_AGENT)
          .header("Accept-Language", sanitizeLanguage(languageCode))
          .accept(MediaType.APPLICATION_JSON)
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(10))
          .block();

      if (response == null) {
        return Optional.empty();
      }

      String displayName = response.path("display_name").asText("").trim();
      return displayName.isBlank() ? Optional.empty() : Optional.of(displayName);
    } catch (Exception ex) {
      log.debug("Nominatim reverse geocode failed: {}", ex.getMessage());
      return Optional.empty();
    }
  }

  private JsonNode executeOverpassQuery(String query) {
    String payload = "data=" + URLEncoder.encode(query, StandardCharsets.UTF_8);

    for (String endpoint : OVERPASS_ENDPOINTS) {
      try {
        JsonNode response = httpClient.post()
            .uri(endpoint)
            .header("User-Agent", USER_AGENT)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .accept(MediaType.APPLICATION_JSON)
            .bodyValue(payload)
            .retrieve()
            .bodyToMono(JsonNode.class)
            .timeout(OVERPASS_HTTP_TIMEOUT)
            .block();

        if (response != null && response.path("elements").isArray()) {
          return response;
        }
      } catch (WebClientResponseException ex) {
        String responseBody = ex.getResponseBodyAsString();
        String bodyPreview = responseBody == null ? "" : responseBody.substring(0, Math.min(220, responseBody.length()));
        log.warn("Overpass query failed on {}: status={} bodyPreview={}",
            endpoint,
            ex.getStatusCode().value(),
            bodyPreview.replaceAll("\\s+", " "));
      } catch (Exception ex) {
        log.warn("Overpass query failed on {}: {}", endpoint, ex.getMessage());
      }
    }
    return null;
  }

  private List<PlaceResult> parseSearchResponse(JsonNode response, String fallbackAddress) {
    List<PlaceResult> results = new ArrayList<>();
    Set<String> seen = new HashSet<>();

    JsonNode elements = response.path("elements");
    if (!elements.isArray()) {
      return results;
    }

    for (JsonNode element : elements) {
      if (results.size() >= MAX_RESULTS * 2) {
        break;
      }

      Map<String, String> tags = extractInterestingTags(element.path("tags"));
      String name = firstNonBlank(tags.get("name"), "");
      if (name.isBlank()) {
        continue;
      }

      double lat = readLat(element);
      double lng = readLng(element);
      if (lat == 0 && lng == 0) {
        continue;
      }

      String address = buildAddress(tags);
      if (address.isBlank()) {
        address = fallbackAddress == null ? "Address unavailable" : fallbackAddress;
      }

      String dedupeKey = (name + "|" + address).toLowerCase(Locale.ROOT);
      if (!seen.add(dedupeKey)) {
        continue;
      }

      String type = element.path("type").asText("");
      long id = element.path("id").asLong(0L);
      if (id <= 0 || type.isBlank()) {
        continue;
      }

      String placeId = type + ":" + id;
      String mapsUrl = buildMapsUrl(lat, lng);
      List<String> types = buildTypes(tags);

      results.add(new PlaceResult(placeId, name, address, lat, lng, mapsUrl, types, tags));
    }

    return results;
  }

  private List<PlaceResult> mergePlaceResults(List<PlaceResult> primary, List<PlaceResult> secondary) {
    List<PlaceResult> merged = new ArrayList<>(primary);
    Set<String> seenPlaceIds = new HashSet<>();
    for (PlaceResult result : merged) {
      seenPlaceIds.add(result.placeId());
    }

    for (PlaceResult result : secondary) {
      if (seenPlaceIds.add(result.placeId())) {
        merged.add(result);
      }
      if (merged.size() >= MAX_RESULTS) {
        break;
      }
    }

    return merged;
  }

  private List<PlaceResult> searchRestaurantsViaNominatimFallback(String location, String languageCode) {
    try {
      JsonNode response = httpClient.get()
          .uri(uriBuilder -> uriBuilder
              .scheme("https")
              .host("nominatim.openstreetmap.org")
              .path("/search")
              .queryParam("q", "restaurants in " + location)
              .queryParam("format", "jsonv2")
              .queryParam("limit", MAX_RESULTS)
              .queryParam("addressdetails", 1)
              .build())
          .header("User-Agent", USER_AGENT)
          .header("Accept-Language", sanitizeLanguage(languageCode))
          .accept(MediaType.APPLICATION_JSON)
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(15))
          .block();

      if (response == null || !response.isArray()) {
        return List.of();
      }

      List<PlaceResult> results = new ArrayList<>();
      Set<String> seen = new HashSet<>();

      for (JsonNode item : response) {
        if (results.size() >= MAX_RESULTS) {
          break;
        }

        String type = normalizeOsmType(item.path("osm_type").asText(""));
        long id = item.path("osm_id").asLong(0L);
        if (type.isBlank() || id <= 0) {
          continue;
        }

        double lat = parseDouble(item.path("lat").asText("0"));
        double lng = parseDouble(item.path("lon").asText("0"));
        if (lat == 0 && lng == 0) {
          continue;
        }

        String placeId = type + ":" + id;
        if (!seen.add(placeId)) {
          continue;
        }

        String displayName = item.path("display_name").asText("Address unavailable").trim();
        String name = firstNonBlank(item.path("name").asText(""), extractNameFromDisplayName(displayName), "Unnamed venue");
        String mapsUrl = buildMapsUrl(lat, lng);

        LinkedHashMap<String, String> tags = new LinkedHashMap<>();
        String klass = item.path("class").asText("");
        String nominatimType = item.path("type").asText("");
        if (!klass.isBlank()) {
          tags.put("class", klass);
        }
        if (!nominatimType.isBlank()) {
          tags.put("type", nominatimType);
        }

        List<String> types = new ArrayList<>();
        if (!nominatimType.isBlank()) {
          types.add(toLabel(nominatimType));
        } else if (!klass.isBlank()) {
          types.add(toLabel(klass));
        } else {
          types.add("Restaurant");
        }

        results.add(new PlaceResult(placeId, name, displayName, lat, lng, mapsUrl, types, tags));
      }

      return results;
    } catch (Exception ex) {
      log.warn("Nominatim fallback venue search failed: {}", ex.getMessage());
      return List.of();
    }
  }

  private Optional<VenueDetails> getPlaceDetailsViaNominatimLookup(String placeId, String languageCode, OsmRef ref) {
    try {
      String prefix = switch (ref.type()) {
        case "node" -> "N";
        case "way" -> "W";
        case "relation" -> "R";
        default -> "";
      };
      if (prefix.isBlank()) {
        return Optional.empty();
      }

      JsonNode response = httpClient.get()
          .uri(uriBuilder -> uriBuilder
              .scheme("https")
              .host("nominatim.openstreetmap.org")
              .path("/lookup")
              .queryParam("osm_ids", prefix + ref.id())
              .queryParam("format", "jsonv2")
              .queryParam("addressdetails", 1)
              .queryParam("extratags", 1)
              .queryParam("namedetails", 1)
              .build())
          .header("User-Agent", USER_AGENT)
          .header("Accept-Language", sanitizeLanguage(languageCode))
          .accept(MediaType.APPLICATION_JSON)
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(12))
          .block();

      if (response == null || !response.isArray() || response.isEmpty()) {
        return Optional.empty();
      }

      JsonNode item = response.get(0);
      double lat = parseDouble(item.path("lat").asText("0"));
      double lng = parseDouble(item.path("lon").asText("0"));
      String displayName = item.path("display_name").asText("Address unavailable").trim();
      String name = firstNonBlank(item.path("name").asText(""), extractNameFromDisplayName(displayName), "Unnamed venue");

      LinkedHashMap<String, String> tags = new LinkedHashMap<>();
      JsonNode extratags = item.path("extratags");
      if (extratags.isObject()) {
        extratags.fields().forEachRemaining(entry -> {
          String key = entry.getKey();
          String value = entry.getValue().asText("").trim();
          if (!value.isBlank()) {
            tags.put(key, value);
          }
        });
      }

      String phone = firstNonBlank(tags.get("phone"), tags.get("contact:phone"), "");
      String website = normalizeWebsite(firstNonBlank(
          tags.get("website"), tags.get("contact:website"), tags.get("url"), ""
      ));
      List<String> openingHours = buildOpeningHours(tags);

      return Optional.of(new VenueDetails(
          placeId,
          name,
          displayName,
          phone,
          website,
          openingHours,
          lat,
          lng,
          buildMapsUrl(lat, lng),
          tags
      ));
    } catch (Exception ex) {
      log.warn("Nominatim lookup fallback for place details failed: {}", ex.getMessage());
      return Optional.empty();
    }
  }

  private VenueDetails toVenueDetailsFromOverpass(String placeId, String languageCode, JsonNode element) {
    Map<String, String> tags = extractInterestingTags(element.path("tags"));

    String name = firstNonBlank(tags.get("name"), "Unnamed venue");
    double lat = readLat(element);
    double lng = readLng(element);

    String address = buildAddress(tags);
    if (address.isBlank() && lat != 0 && lng != 0) {
      address = reverseGeocode(lat, lng, languageCode).orElse("");
    }
    if (address.isBlank()) {
      address = "Address unavailable";
    }

    String phone = firstNonBlank(tags.get("phone"), tags.get("contact:phone"), tags.get("contact:mobile"), "");
    String website = normalizeWebsite(firstNonBlank(
        tags.get("website"), tags.get("contact:website"), tags.get("contact:url"), ""
    ));

    List<String> openingHours = buildOpeningHours(tags);
    String mapsUrl = buildMapsUrl(lat, lng);

    return new VenueDetails(
        placeId,
        name,
        address,
        phone,
        website,
        openingHours,
        lat,
        lng,
        mapsUrl,
        tags
    );
  }

  private String buildPrimarySearchQuery(double lat, double lng) {
    return String.format(
        Locale.US,
        """
        [out:json][timeout:15];
        (
          node["amenity"~"restaurant|cafe|fast_food|food_court|bar|pub|ice_cream"](around:%d,%.6f,%.6f);
          node["shop"="bakery"](around:%d,%.6f,%.6f);
        );
        out body %d;
        """,
        SEARCH_RADIUS_METERS, lat, lng,
        SEARCH_RADIUS_METERS, lat, lng,
        MAX_RESULTS * 3
    );
  }

  private String buildSecondarySearchQuery(double lat, double lng) {
    return String.format(
        Locale.US,
        """
        [out:json][timeout:18];
        (
          way["amenity"~"restaurant|cafe|fast_food|food_court|bar|pub|ice_cream"](around:%d,%.6f,%.6f);
          relation["amenity"~"restaurant|cafe|fast_food|food_court|bar|pub|ice_cream"](around:%d,%.6f,%.6f);
          way["shop"="bakery"](around:%d,%.6f,%.6f);
          relation["shop"="bakery"](around:%d,%.6f,%.6f);
        );
        out body center %d;
        """,
        SECONDARY_RADIUS_METERS, lat, lng,
        SECONDARY_RADIUS_METERS, lat, lng,
        SECONDARY_RADIUS_METERS, lat, lng,
        SECONDARY_RADIUS_METERS, lat, lng,
        MAX_RESULTS * 3
    );
  }

  private String buildDetailQuery(OsmRef ref) {
    return """
        [out:json][timeout:20];
        %s(%d);
        out body center 1;
        """.formatted(ref.type(), ref.id());
  }

  private OsmRef parsePlaceId(String placeId) {
    if (placeId == null || placeId.isBlank()) {
      throw new IllegalStateException("Invalid place id.");
    }

    String normalizedPlaceId = placeId.trim();
    String[] parts;
    if (normalizedPlaceId.contains(":")) {
      parts = normalizedPlaceId.split(":", 2);
    } else if (normalizedPlaceId.startsWith("osm-")) {
      parts = normalizedPlaceId.substring(4).split("-", 2);
    } else {
      parts = new String[0];
    }

    if (parts.length != 2) {
      throw new IllegalStateException("Invalid place id format. Expected type:id");
    }

    String type = parts[0].trim().toLowerCase(Locale.ROOT);
    if (!type.equals("node") && !type.equals("way") && !type.equals("relation")) {
      throw new IllegalStateException("Invalid OSM element type in place id.");
    }

    try {
      long id = Long.parseLong(parts[1].trim());
      if (id <= 0) {
        throw new IllegalStateException("Invalid place id value.");
      }
      return new OsmRef(type, id);
    } catch (NumberFormatException ex) {
      throw new IllegalStateException("Invalid numeric id in place id.");
    }
  }

  private Map<String, String> extractInterestingTags(JsonNode tagsNode) {
    LinkedHashMap<String, String> tags = new LinkedHashMap<>();
    if (tagsNode == null || !tagsNode.isObject()) {
      return tags;
    }

    tagsNode.fields().forEachRemaining(entry -> {
      String key = entry.getKey();
      String value = entry.getValue().asText("").trim();
      if (value.isBlank()) {
        return;
      }
      if (isInterestingTagKey(key)) {
        tags.put(key, value);
      }
    });

    return tags;
  }

  private boolean isInterestingTagKey(String key) {
    if (EXACT_TAG_KEYS.contains(key)) {
      return true;
    }
    for (String prefix : TAG_PREFIXES) {
      if (key.startsWith(prefix)) {
        return true;
      }
    }
    return false;
  }

  private List<String> buildTypes(Map<String, String> tags) {
    List<String> types = new ArrayList<>();

    String amenity = firstNonBlank(tags.get("amenity"), tags.get("shop"), tags.get("type"), "");
    if (!amenity.isBlank()) {
      types.add(toLabel(amenity));
    }

    String cuisine = firstNonBlank(tags.get("cuisine"), "");
    if (!cuisine.isBlank()) {
      Arrays.stream(cuisine.split("[;,]"))
          .map(String::trim)
          .filter(value -> !value.isBlank())
          .map(this::toLabel)
          .limit(3)
          .forEach(types::add);
    }

    if (types.isEmpty()) {
      types.add("Restaurant");
    }

    return types.stream().distinct().limit(4).toList();
  }

  private String buildAddress(Map<String, String> tags) {
    String full = firstNonBlank(tags.get("addr:full"), "");
    if (!full.isBlank()) {
      return full;
    }

    String line1 = joinNotBlank(" ", tags.get("addr:housenumber"), tags.get("addr:street"));
    if (line1.isBlank()) {
      line1 = firstNonBlank(tags.get("addr:place"), "");
    }

    LinkedHashSet<String> parts = new LinkedHashSet<>();
    if (!line1.isBlank()) {
      parts.add(line1);
    }
    addIfPresent(parts, tags.get("addr:suburb"));
    addIfPresent(parts, tags.get("addr:neighbourhood"));
    addIfPresent(parts, firstNonBlank(tags.get("addr:city"), tags.get("addr:town"), tags.get("addr:village"), ""));
    addIfPresent(parts, tags.get("addr:state"));
    addIfPresent(parts, tags.get("addr:postcode"));
    addIfPresent(parts, tags.get("addr:country"));

    return String.join(", ", parts);
  }

  private List<String> buildOpeningHours(Map<String, String> tags) {
    List<String> lines = new ArrayList<>();

    String openingHours = firstNonBlank(tags.get("opening_hours"), "");
    if (!openingHours.isBlank()) {
      for (String part : openingHours.split(";")) {
        String trimmed = part.trim();
        if (!trimmed.isBlank()) {
          lines.add(trimmed);
        }
      }
    }

    String note = firstNonBlank(tags.get("opening_hours:covid19"), tags.get("service_times"), "");
    if (!note.isBlank()) {
      lines.add(note);
    }

    return lines.stream().distinct().toList();
  }

  private double readLat(JsonNode element) {
    if (element.hasNonNull("lat")) {
      return element.path("lat").asDouble(0);
    }
    return element.path("center").path("lat").asDouble(0);
  }

  private double readLng(JsonNode element) {
    if (element.hasNonNull("lon")) {
      return element.path("lon").asDouble(0);
    }
    return element.path("center").path("lon").asDouble(0);
  }

  private String buildMapsUrl(double lat, double lng) {
    if (lat == 0 && lng == 0) {
      return "https://www.openstreetmap.org";
    }
    return String.format(
        Locale.US,
        "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=18/%.6f/%.6f",
        lat, lng, lat, lng
    );
  }

  private String sanitizeLanguage(String languageCode) {
    String language = languageCode == null ? "" : languageCode.trim();
    return language.isBlank() ? "en" : language;
  }

  private String normalizeWebsite(String website) {
    String value = website == null ? "" : website.trim();
    if (value.isBlank()) {
      return "";
    }
    if (value.startsWith("http://") || value.startsWith("https://")) {
      return value;
    }
    return "https://" + value;
  }

  private String toLabel(String raw) {
    String[] words = raw.replace('_', ' ').split("\\s+");
    StringBuilder sb = new StringBuilder();
    for (String word : words) {
      if (word.isBlank()) {
        continue;
      }
      if (!sb.isEmpty()) {
        sb.append(' ');
      }
      sb.append(word.substring(0, 1).toUpperCase(Locale.ROOT));
      if (word.length() > 1) {
        sb.append(word.substring(1).toLowerCase(Locale.ROOT));
      }
    }
    return sb.toString().trim();
  }

  private String normalizeOsmType(String value) {
    String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    if (normalized.equals("node") || normalized.equals("way") || normalized.equals("relation")) {
      return normalized;
    }
    return "";
  }

  private String extractNameFromDisplayName(String displayName) {
    if (displayName == null || displayName.isBlank()) {
      return "";
    }
    String[] parts = displayName.split(",");
    return parts.length > 0 ? parts[0].trim() : displayName.trim();
  }

  private double parseDouble(String value) {
    try {
      return Double.parseDouble(value);
    } catch (Exception ex) {
      return 0;
    }
  }

  private String firstNonBlank(String... values) {
    if (values == null) {
      return "";
    }
    for (String value : values) {
      if (value != null && !value.isBlank()) {
        return value.trim();
      }
    }
    return "";
  }

  private String joinNotBlank(String delimiter, String... parts) {
    List<String> values = new ArrayList<>();
    if (parts != null) {
      for (String part : parts) {
        if (part != null && !part.isBlank()) {
          values.add(part.trim());
        }
      }
    }
    return String.join(delimiter, values);
  }

  private void addIfPresent(Set<String> set, String value) {
    if (value != null && !value.isBlank()) {
      set.add(value.trim());
    }
  }

  private record GeoPoint(double lat, double lng, String displayName) {}

  private record OsmRef(String type, long id) {}
}
