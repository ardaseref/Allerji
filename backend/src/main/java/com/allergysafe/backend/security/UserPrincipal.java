package com.allergysafe.backend.security;

public record UserPrincipal(
    Long userId,
    String email
) {}
