package com.allergysafe.backend.dto;

import java.util.List;

/**
 * Represents a single place result from OpenStreetMap (Nominatim + Overpass).
 * Contains only verified, real-world venue data.
 */
public record PlaceResult(
    String placeId,
    String name,
    String address,
    double lat,
    double lng,
    String googleMapsUrl,
    double rating,
    int userRatingCount,
    List<String> types
) {}
