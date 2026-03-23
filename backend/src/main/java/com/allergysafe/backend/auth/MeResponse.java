package com.allergysafe.backend.auth;

import java.util.List;

public record MeResponse(
    Long id,
    String email,
    String preferredLanguage,
    List<String> savedAllergies
) {}
