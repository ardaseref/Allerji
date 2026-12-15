package com.allergysafe.backend.service;

import com.allergysafe.backend.dto.SavedVenueRequest;
import com.allergysafe.backend.dto.VenueRecommendation;
import com.allergysafe.backend.model.AppUser;
import com.allergysafe.backend.model.SavedVenue;
import com.allergysafe.backend.repository.AppUserRepository;
import com.allergysafe.backend.repository.SavedVenueRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class SavedVenueService {
  private final SavedVenueRepository savedVenueRepository;
  private final AppUserRepository appUserRepository;

  public SavedVenueService(SavedVenueRepository savedVenueRepository, AppUserRepository appUserRepository) {
    this.savedVenueRepository = savedVenueRepository;
    this.appUserRepository = appUserRepository;
  }

  public List<VenueRecommendation> listSaved(Long userId) {
    return savedVenueRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
        .map(this::toRecommendation)
        .toList();
  }

  public VenueRecommendation saveVenue(Long userId, SavedVenueRequest request) {
    AppUser user = appUserRepository.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
    String venueKey = buildVenueKey(request.venueName(), request.address());
    if (savedVenueRepository.existsByUserIdAndVenueKey(userId, venueKey)) {
      return savedVenueRepository.findByUserIdAndVenueKey(userId, venueKey).map(this::toRecommendation).orElseThrow();
    }
    SavedVenue venue = new SavedVenue();
    venue.setUser(user);
    venue.setVenueName(request.venueName().trim());
    venue.setVenueType(request.venueType().trim());
    venue.setAiAnalysis(request.aiAnalysis().trim());
    venue.setRiskLevel(request.riskLevel().trim());
    venue.setAddress(request.address().trim());
    venue.setDistrict(request.district().trim());
    venue.setMapsQuery(request.mapsQuery().trim());
    venue.setDescription(request.description().trim());
    venue.setSafetyTips(String.join("||", request.safetyTips()));
    venue.setSafetyInferenceSummary(request.safetyInferenceSummary() != null ? request.safetyInferenceSummary().trim() : "");
    venue.setVenueKey(venueKey);
    // Map provider fields
    venue.setPlaceId(request.placeId() != null ? request.placeId() : "");
    venue.setMapsUrl(request.mapsUrl() != null ? request.mapsUrl() : "");
    venue.setLat(request.lat());
    venue.setLng(request.lng());
    venue.setRating(request.rating());
    venue.setUserRatingCount(request.userRatingCount());
    return toRecommendation(savedVenueRepository.save(venue));
  }

  public void unsaveVenue(Long userId, String venueKey) {
    savedVenueRepository.findByUserIdAndVenueKey(userId, venueKey).ifPresent(savedVenueRepository::delete);
  }

  private VenueRecommendation toRecommendation(SavedVenue venue) {
    List<String> tips = venue.getSafetyTips().isBlank() ? List.of() : List.of(venue.getSafetyTips().split("\\|\\|"));
    String mapsUrl = venue.getMapsUrl() != null && !venue.getMapsUrl().isBlank()
        ? venue.getMapsUrl()
        : "https://www.openstreetmap.org/search?query=" +
          URLEncoder.encode(venue.getMapsQuery(), StandardCharsets.UTF_8);
    return new VenueRecommendation(
        venue.getVenueName(),
        venue.getVenueType(),
        venue.getAiAnalysis(),
        venue.getRiskLevel(),
        venue.getSafetyInferenceSummary(),
        venue.getAddress(),
        venue.getDistrict(),
        venue.getMapsQuery(),
        mapsUrl,
        venue.getDescription(),
        tips,
        venue.getVenueKey(),
        true,
        venue.getPlaceId(),
        venue.getLat(),
        venue.getLng(),
        venue.getRating(),
        venue.getUserRatingCount()
    );
  }

  public static String buildVenueKey(String venueName, String address) {
    return (venueName.trim().toLowerCase() + "|" + address.trim().toLowerCase())
        .replaceAll("[^a-z0-9|]+", "-");
  }
}
