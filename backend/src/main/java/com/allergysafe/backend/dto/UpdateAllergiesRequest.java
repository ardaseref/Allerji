package com.allergysafe.backend.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

public record UpdateAllergiesRequest(
    @NotNull List<String> allergies
) {}
