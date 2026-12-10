package com.orbitaldeck.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateWatchlistAsteroidRequest(
        @NotBlank(message = "NEO reference ID is required")
        @Size(max = 64, message = "NEO reference ID must not exceed 64 characters")
        String neoReferenceId,

        @NotBlank(message = "Asteroid name is required")
        @Size(max = 255, message = "Asteroid name must not exceed 255 characters")
        String asteroidName,

        @NotNull(message = "Alert threshold lunar distance is required")
        @DecimalMin(value = "0.0001", message = "Alert threshold lunar distance must be positive")
        BigDecimal alertThresholdLunarDist,

        Boolean notifyOnHazardous
) {
}
