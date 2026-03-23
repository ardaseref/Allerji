package com.allergysafe.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SavedVenueRequest(
    @NotBlank @Size(max = 180) String venueName,
    @NotBlank @Size(max = 120) String venueType,
    @NotBlank @Size(max = 1000) String aiAnalysis,
    @NotBlank String riskLevel,
    @NotBlank @Size(max = 280) String address,
    @NotBlank @Size(max = 120) String district,
    @NotBlank @Size(max = 280) String mapsQuery,
    @NotBlank @Size(max = 1500) String description,
    @NotEmpty List<@NotBlank @Size(max = 180) String> safetyTips,
    // Google Places fields (optional for backward compat)
    String placeId,
    String googleMapsUrl,
    double lat,
    double lng,
    double rating,
    int userRatingCount
) {}
