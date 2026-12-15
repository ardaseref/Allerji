package com.allergysafe.backend.dto;

import java.util.List;
import java.util.Map;

public record VenueDetails(
    String placeId,
    String name,
    String formattedAddress,
    String phone,
    String website,
    List<String> openingHours,
    double lat,
    double lng,
    String mapsUrl,
    Map<String, String> osmTags
) {}
