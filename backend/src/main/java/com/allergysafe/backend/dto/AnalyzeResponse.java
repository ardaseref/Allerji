package com.allergysafe.backend.dto;

import java.util.List;

public record AnalyzeResponse(
    List<VenueRecommendation> venues,
    String modelUsed,
    boolean fallbackUsed,
    int cooldownSeconds,
    String limitationNote,
    int totalFound
) {}
