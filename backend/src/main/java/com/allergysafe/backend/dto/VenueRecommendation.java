package com.allergysafe.backend.dto;

import java.util.List;

public record VenueRecommendation(
    String venueName,
    String venueType,
    String aiAnalysis,
    String riskLevel,
    String address,
    String district,
    String mapsQuery,
    String mapsUrl,
    String description,
    List<String> safetyTips,
    String venueKey,
    boolean saved,
    // Google Places fields
    String placeId,
    String googleMapsUrl,
    double lat,
    double lng,
    double rating,
    int userRatingCount
) {}
