package com.orbitaldeck.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WatchlistAsteroidDto(
        UUID id,
        String neoReferenceId,
        String asteroidName,
        BigDecimal alertThresholdLunarDist,
        boolean notifyOnHazardous,
        Instant createdAt
) {
}
