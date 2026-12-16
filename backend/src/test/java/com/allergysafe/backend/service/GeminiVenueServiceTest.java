package com.allergysafe.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.allergysafe.backend.dto.AnalyzeRequest;
import com.allergysafe.backend.dto.AnalyzeResponse;
import com.allergysafe.backend.dto.PlaceResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class GeminiVenueServiceTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  private List<PlaceResult> samplePlaces() {
    return List.of(
        new PlaceResult(
            "osm-node-1",
            "Green Bistro",
            "Main St 12, Giessen, Germany",
            50.5841,
            8.6784,
            "https://www.openstreetmap.org/node/1",
            List.of("Restaurant"),
            Map.of("cuisine", "mediterranean", "diet:gluten_free", "yes")
        ),
        new PlaceResult(
            "osm-node-2",
            "Corner Bakery",
            "Market Sq 4, Giessen, Germany",
            50.5850,
            8.6790,
            "",
            List.of("Bakery"),
            Map.of("amenity", "cafe", "diet:vegan", "only")
        )
    );
  }

  private String wrapGeminiTextResponse(String textPayload) throws Exception {
    return objectMapper.writeValueAsString(
        Map.of(
            "candidates",
            List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", textPayload)))))
        )
    );
  }

  private ClientResponse jsonResponse(HttpStatus status, String body) {
    return ClientResponse.create(status)
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .body(body)
        .build();
  }

  @Test
  void throwsWhenApiKeyIsBlank() {
    PlacesService placesService = mock(PlacesService.class);
    GeminiVenueService service = new GeminiVenueService(
        objectMapper, WebClient.builder(), "   ", placesService
    );
    AnalyzeRequest req = new AnalyzeRequest("Giessen", List.of("Gluten"), "en");

    assertThrows(IllegalStateException.class, () -> service.analyze(req));
  }

  @Test
  void parsesOsmGroundedJsonAndBackfillsUnanalyzedVenues() throws Exception {
    PlacesService placesService = mock(PlacesService.class);
    when(placesService.searchRestaurants("Giessen", "en")).thenReturn(samplePlaces());

    String modelJson = """
        ```json
        {"analyses":[{"venueIndex":0,"riskLevel":"low","aiAnalysis":"Tagged gluten-free options.","safetyInferenceSummary":"OSM diet tag indicates dedicated options.","description":"Suitable for gluten-sensitive diners.","safetyTips":["Confirm separate prep surface"],"venueType":"Restaurant"}]}
        ```
        """;
    String wrapped = wrapGeminiTextResponse(modelJson);
    ExchangeFunction exchange = req -> Mono.just(jsonResponse(HttpStatus.OK, wrapped));

    GeminiVenueService service = new GeminiVenueService(
        objectMapper, WebClient.builder().exchangeFunction(exchange), "test-key", placesService
    );

    AnalyzeResponse response = service.analyze(new AnalyzeRequest("Giessen", List.of("Gluten"), "en"));

    assertEquals("gemini-2.5-flash-lite", response.modelUsed());
    assertFalse(response.fallbackUsed());
    assertEquals(2, response.venues().size());
    assertEquals("Green Bistro", response.venues().get(0).venueName());
    assertEquals("Low", response.venues().get(0).riskLevel());
    assertEquals("Corner Bakery", response.venues().get(1).venueName());
    assertEquals("Medium", response.venues().get(1).riskLevel());
  }

  @Test
  void returnsDeterministicOsmFallbackOnMalformedGeminiJson() throws Exception {
    PlacesService placesService = mock(PlacesService.class);
    when(placesService.searchRestaurants("Giessen", "en")).thenReturn(samplePlaces());

    String wrapped = wrapGeminiTextResponse("{not valid json!!!");
    ExchangeFunction exchange = req -> Mono.just(jsonResponse(HttpStatus.OK, wrapped));

    GeminiVenueService service = new GeminiVenueService(
        objectMapper, WebClient.builder().exchangeFunction(exchange), "test-key", placesService
    );

    AnalyzeResponse response = service.analyze(new AnalyzeRequest("Giessen", List.of("Gluten"), "en"));

    assertEquals(2, response.venues().size());
    assertEquals("Green Bistro", response.venues().get(0).venueName());
    assertEquals("Medium", response.venues().get(0).riskLevel());
    assertTrue(response.limitationNote().contains("AI analysis unavailable"));
  }

  @Test
  void fallsBackToSecondaryGeminiModelOnRateLimit() throws Exception {
    PlacesService placesService = mock(PlacesService.class);
    when(placesService.searchRestaurants("Giessen", "en")).thenReturn(samplePlaces());

    String okPayload = wrapGeminiTextResponse(
        "{\"analyses\":[{\"venueIndex\":0,\"riskLevel\":\"High\",\"aiAnalysis\":\"Flour dust risk.\",\"safetyInferenceSummary\":\"Bakery context.\",\"description\":\"Ask staff.\",\"safetyTips\":[\"Confirm ingredients\"],\"venueType\":\"Restaurant\"}]}"
    );
    AtomicInteger calls = new AtomicInteger();
    ExchangeFunction exchange = req -> {
      if (calls.getAndIncrement() == 0) {
        return Mono.just(jsonResponse(HttpStatus.TOO_MANY_REQUESTS, "{\"error\":\"rate limit\"}"));
      }
      return Mono.just(jsonResponse(HttpStatus.OK, okPayload));
    };

    GeminiVenueService service = new GeminiVenueService(
        objectMapper, WebClient.builder().exchangeFunction(exchange), "test-key", placesService
    );

    AnalyzeResponse response = service.analyze(new AnalyzeRequest("Giessen", List.of("Gluten"), "en"));

    assertEquals(2, calls.get());
    assertEquals("gemini-2.5-flash", response.modelUsed());
    assertTrue(response.fallbackUsed());
    assertEquals("High", response.venues().get(0).riskLevel());
  }
}
