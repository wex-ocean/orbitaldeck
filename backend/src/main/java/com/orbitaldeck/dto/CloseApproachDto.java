package com.orbitaldeck.dto;

import java.time.LocalDate;

public record CloseApproachDto(
        LocalDate closeApproachDate,
        String closeApproachDateFull,
        double relativeVelocityKmh,
        double missDistanceKm,
        double lunarDistance,
        String orbitingBody
) {
}
