package com.allergysafe.backend.service;

import com.allergysafe.backend.dto.PlaceResult;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Finds REAL venues using OpenStreetMap — completely free, no API key required.
 *
 * Two-step process:
 *   1. Nominatim: geocode location text → lat/lng
 *   2. Overpass API: query restaurants/cafes near those coordinates
 */
@Service
public class PlacesService {

  private static final int MAX_RESULTS = 12;
  private static final int SEARCH_RADIUS_METERS = 2000;
  private static final String USER_AGENT = "AllergySafe/1.0 (allergy-safe venue finder; educational project)";

  private final WebClient httpClient;

  public PlacesService(WebClient.Builder webClientBuilder) {
    this.httpClient = webClientBuilder.clone()
        .defaultHeader("User-Agent", USER_AGENT)
        .build();
  }

  /** OpenStreetMap is always available — no API key needed. */
  public boolean isAvailable() {
    return true;
  }

  /**
   * Search for real restaurants/cafes near the given location string.
   */
  public List<PlaceResult> searchRestaurants(String location, String languageCode) {
    try {
      double[] coords = geocode(location, languageCode);
      if (coords == null) {
        System.err.println("[PlacesService] Geocoding returned null for: " + location);
        return List.of();
      }
      System.out.println("[PlacesService] Geocoded '" + location + "' -> lat=" + coords[0] + ", lng=" + coords[1]);

      List<PlaceResult> results = queryOverpass(coords[0], coords[1]);
      System.out.println("[PlacesService] Overpass returned " + results.size() + " venues");
      return results;
    } catch (Exception e) {
      System.err.println("[PlacesService] OpenStreetMap search failed: " + e.getMessage());
      e.printStackTrace();
      return List.of();
    }
  }

  // =====================================================
  // STEP 1: Nominatim Geocoding (free, no key)
  // =====================================================
  private double[] geocode(String location, String languageCode) {
    try {
      String lang = "tr".equals(languageCode) ? "tr,en" : "en,tr";
      // Build full URL manually to avoid WebClient template variable double-encoding
      String fullUrl = "https://nominatim.openstreetmap.org/search?q="
          + URLEncoder.encode(location, StandardCharsets.UTF_8)
          + "&format=json&limit=1&addressdetails=0&accept-language=" + lang;

      System.out.println("[PlacesService] Nominatim URL: " + fullUrl);

      JsonNode response = httpClient.get()
          .uri(URI.create(fullUrl))
          .header("Accept-Language", lang)
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(10))
          .block();

      if (response == null || !response.isArray() || response.isEmpty()) {
        System.err.println("[PlacesService] Nominatim returned empty for: " + location);
        return null;
      }

      JsonNode first = response.get(0);
      // Nominatim returns lat/lon as STRINGS
      String latStr = first.path("lat").asText("");
      String lonStr = first.path("lon").asText("");

      System.out.println("[PlacesService] Nominatim raw lat=" + latStr + ", lon=" + lonStr);

      if (latStr.isBlank() || lonStr.isBlank()) return null;

      double lat = Double.parseDouble(latStr);
      double lon = Double.parseDouble(lonStr);

      if (lat == 0.0 && lon == 0.0) return null;
      return new double[]{lat, lon};
    } catch (Exception e) {
      System.err.println("[PlacesService] Nominatim geocoding failed: " + e.getMessage());
      e.printStackTrace();
      return null;
    }
  }

  // =====================================================
  // STEP 2: Overpass API Query (free, no key)
  // =====================================================
  private List<PlaceResult> queryOverpass(double lat, double lng) {
    // CRITICAL: Use Locale.US to force dot decimal separator
    String latStr = String.format(Locale.US, "%.7f", lat);
    String lngStr = String.format(Locale.US, "%.7f", lng);

    // Use Overpass POST method to avoid URL length/encoding issues
    String query = "[out:json][timeout:15];"
        + "("
        + "node[\"amenity\"=\"restaurant\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "node[\"amenity\"=\"cafe\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "node[\"amenity\"=\"fast_food\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "node[\"amenity\"=\"bakery\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "way[\"amenity\"=\"restaurant\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "way[\"amenity\"=\"cafe\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + "way[\"amenity\"=\"fast_food\"][\"name\"](around:" + SEARCH_RADIUS_METERS + "," + latStr + "," + lngStr + ");"
        + ");"
        + "out center body " + (MAX_RESULTS + 5) + ";";

    System.out.println("[PlacesService] Overpass query length: " + query.length());
    System.out.println("[PlacesService] Overpass query (first 200 chars): " + query.substring(0, Math.min(200, query.length())));

    try {
      // Use POST instead of GET to avoid URL encoding/length problems
      JsonNode response = httpClient.post()
          .uri(URI.create("https://overpass-api.de/api/interpreter"))
          .contentType(MediaType.APPLICATION_FORM_URLENCODED)
          .bodyValue("data=" + URLEncoder.encode(query, StandardCharsets.UTF_8))
          .retrieve()
          .bodyToMono(JsonNode.class)
          .timeout(Duration.ofSeconds(25))
          .block();

      return parseOverpassResponse(response);
    } catch (Exception e) {
      System.err.println("[PlacesService] Overpass API query failed: " + e.getMessage());
      e.printStackTrace();
      return List.of();
    }
  }

  private List<PlaceResult> parseOverpassResponse(JsonNode response) {
    List<PlaceResult> results = new ArrayList<>();
    if (response == null) {
      System.err.println("[PlacesService] Overpass response is null");
      return results;
    }

    JsonNode elements = response.path("elements");
    if (!elements.isArray()) {
      System.err.println("[PlacesService] Overpass response has no 'elements' array. Full response: "
          + response.toString().substring(0, Math.min(500, response.toString().length())));
      return results;
    }

    System.out.println("[PlacesService] Overpass returned " + elements.size() + " raw elements");

    for (JsonNode el : elements) {
      if (results.size() >= MAX_RESULTS) break;

      JsonNode tags = el.path("tags");
      String name = tags.path("name").asText("").trim();

      if (name.isBlank()) continue;

      // Get coordinates
      double elLat, elLng;
      if (el.has("lat") && el.has("lon")) {
        elLat = el.path("lat").asDouble(0.0);
        elLng = el.path("lon").asDouble(0.0);
      } else if (el.has("center")) {
        elLat = el.path("center").path("lat").asDouble(0.0);
        elLng = el.path("center").path("lon").asDouble(0.0);
      } else {
        continue;
      }

      if (elLat == 0.0 && elLng == 0.0) continue;

      // Build address from OSM tags
      String street = tags.path("addr:street").asText("");
      String houseNumber = tags.path("addr:housenumber").asText("");
      String city = tags.path("addr:city").asText("");
      String district = tags.path("addr:district").asText("");
      String neighbourhood = tags.path("addr:neighbourhood").asText("");
      String postcode = tags.path("addr:postcode").asText("");
      String fullAddress = tags.path("addr:full").asText("");

      String address;
      if (!fullAddress.isBlank()) {
        address = fullAddress;
      } else {
        address = buildAddress(street, houseNumber, neighbourhood, district, city, postcode);
      }
      if (address.isBlank()) {
        address = String.format(Locale.US, "%.4f, %.4f", elLat, elLng);
      }

      String amenity = tags.path("amenity").asText("restaurant");
      String cuisine = tags.path("cuisine").asText("");

      List<String> types = new ArrayList<>();
      types.add(amenity);
      if (!cuisine.isBlank()) {
        for (String c : cuisine.split(";")) {
          String trimmed = c.trim();
          if (!trimmed.isBlank()) types.add(trimmed);
        }
      }

      String googleMapsUrl = String.format(Locale.US,
          "https://www.google.com/maps/search/?api=1&query=%f,%f", elLat, elLng);

      String osmType = el.path("type").asText("node");
      long osmId = el.path("id").asLong(0);
      String placeId = "osm-" + osmType + "-" + osmId;

      results.add(new PlaceResult(
          placeId, name, address, elLat, elLng,
          googleMapsUrl, 0.0, 0, types
      ));
    }

    return results;
  }

  private String buildAddress(String street, String houseNumber, String neighbourhood,
                               String district, String city, String postcode) {
    StringBuilder sb = new StringBuilder();
    if (!street.isBlank()) {
      sb.append(street);
      if (!houseNumber.isBlank()) sb.append(" ").append(houseNumber);
    }
    if (!neighbourhood.isBlank()) {
      if (sb.length() > 0) sb.append(", ");
      sb.append(neighbourhood);
    }
    if (!district.isBlank()) {
      if (sb.length() > 0) sb.append(", ");
      sb.append(district);
    }
    if (!city.isBlank()) {
      if (sb.length() > 0) sb.append(", ");
      sb.append(city);
    }
    if (!postcode.isBlank()) {
      if (sb.length() > 0) sb.append(" ");
      sb.append(postcode);
    }
    return sb.toString().trim();
  }
}
