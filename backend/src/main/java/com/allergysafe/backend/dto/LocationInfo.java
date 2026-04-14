package com.allergysafe.backend.dto;

import java.util.List;

/**
 * Groups location-related fields to reduce constructor parameter count.
 */
public record LocationInfo(
    String placeId,
    String googleMapsUrl,
    double lat,
    double lng,
    double rating,
    int userRatingCount
) {}
