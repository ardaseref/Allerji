package com.allergysafe.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
    @NotNull List<@Size(max = 180) String> safetyTips,
    @Size(max = 500) String safetyInferenceSummary,
    String placeId,
    String mapsUrl,
    double lat,
    double lng,
    double rating,
    int userRatingCount
) {}
