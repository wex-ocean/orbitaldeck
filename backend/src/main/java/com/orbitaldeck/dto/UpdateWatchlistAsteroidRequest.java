package com.orbitaldeck.dto;

import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;

public record UpdateWatchlistAsteroidRequest(
        @DecimalMin(value = "0.0001", message = "Alert threshold lunar distance must be positive")
        BigDecimal alertThresholdLunarDist,
        Boolean notifyOnHazardous
) {
}
