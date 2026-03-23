package com.allergysafe.backend.auth;

public record AuthResponse(
    String token,
    String email,
    String preferredLanguage
) {}
