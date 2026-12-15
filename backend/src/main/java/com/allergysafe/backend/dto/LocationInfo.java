package com.allergysafe.backend.dto;

/**
 * Groups location-related fields to reduce constructor parameter count.
 */
public record LocationInfo(
        String placeId,
        String mapsUrl,
        double lat,
        double lng,
        double rating,
        int userRatingCount) {
}
