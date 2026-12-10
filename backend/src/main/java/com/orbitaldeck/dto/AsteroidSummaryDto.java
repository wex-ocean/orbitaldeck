package com.orbitaldeck.dto;

import java.time.LocalDate;

public record AsteroidSummaryDto(
        String neoReferenceId,
        String name,
        double avgDiameterKm,
        double missDistanceKm,
        double lunarDistance,
        LocalDate closeApproachDate,
        boolean hazardous
) {
}
