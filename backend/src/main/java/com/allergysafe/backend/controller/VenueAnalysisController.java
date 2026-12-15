package com.allergysafe.backend.controller;

import com.allergysafe.backend.dto.AnalyzeRequest;
import com.allergysafe.backend.dto.AnalyzeResponse;
import com.allergysafe.backend.dto.VenueDetails;
import com.allergysafe.backend.service.GeminiVenueService;
import com.allergysafe.backend.service.PlacesService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/venues")
public class VenueAnalysisController {

  private final GeminiVenueService geminiVenueService;
  private final PlacesService placesService;

  public VenueAnalysisController(GeminiVenueService geminiVenueService, PlacesService placesService) {
    this.geminiVenueService = geminiVenueService;
    this.placesService = placesService;
  }

  @PostMapping("/analyze")
  public AnalyzeResponse analyze(@Valid @RequestBody AnalyzeRequest request) {
    return geminiVenueService.analyze(request);
  }

  @GetMapping("/details/{placeId}")
  public VenueDetails getDetails(@PathVariable String placeId,
                                 @RequestParam(defaultValue = "en") String languageCode) {
    return placesService.getPlaceDetails(placeId, languageCode);
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<Map<String, String>> handleServiceError(IllegalStateException ex) {
    if (ex.getMessage() != null && ex.getMessage().startsWith("RATE_LIMIT")) {
      return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .body(Map.of("message", ex.getMessage()));
    }
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(Map.of("message", ex.getMessage()));
  }
}
