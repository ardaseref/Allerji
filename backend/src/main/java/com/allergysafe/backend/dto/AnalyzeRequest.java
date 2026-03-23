package com.allergysafe.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record AnalyzeRequest(
    @NotBlank(message = "location is required")
    @Size(max = 120, message = "location is too long")
    String location,

    @NotEmpty(message = "at least one allergy is required")
    @Size(max = 10, message = "too many allergies")
    List<@NotBlank @Size(max = 40) String> selectedAllergies,

    @Pattern(regexp = "en|tr")
    String language
) {}
