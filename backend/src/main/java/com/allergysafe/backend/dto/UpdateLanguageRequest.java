package com.allergysafe.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record UpdateLanguageRequest(
    @NotBlank @Pattern(regexp = "en|tr") String language
) {}
