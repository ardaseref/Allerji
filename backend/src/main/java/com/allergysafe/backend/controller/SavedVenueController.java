package com.allergysafe.backend.controller;

import com.allergysafe.backend.dto.SavedVenueRequest;
import com.allergysafe.backend.dto.VenueRecommendation;
import com.allergysafe.backend.security.UserPrincipal;
import com.allergysafe.backend.service.SavedVenueService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/saved-venues")
public class SavedVenueController {
  private final SavedVenueService savedVenueService;

  public SavedVenueController(SavedVenueService savedVenueService) {
    this.savedVenueService = savedVenueService;
  }

  @GetMapping
  public ResponseEntity<?> list(@AuthenticationPrincipal UserPrincipal principal) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    List<VenueRecommendation> venues = savedVenueService.listSaved(principal.userId());
    return ResponseEntity.ok(Map.of("venues", venues));
  }

  @PostMapping
  public ResponseEntity<?> save(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody SavedVenueRequest request
  ) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    VenueRecommendation saved = savedVenueService.saveVenue(principal.userId(), request);
    return ResponseEntity.ok(saved);
  }

  @DeleteMapping("/{venueKey}")
  public ResponseEntity<?> unsave(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable String venueKey
  ) {
    if (principal == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Unauthorized"));
    }
    savedVenueService.unsaveVenue(principal.userId(), venueKey);
    return ResponseEntity.ok(Map.of("success", true));
  }
}
