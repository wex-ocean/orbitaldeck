package com.orbitaldeck.dto;

public record OrbitalDataDto(
        String orbitId,
        String orbitDeterminationDate,
        String firstObservationDate,
        String lastObservationDate,
        String orbitalPeriodDays,
        String eccentricity,
        String inclinationDeg,
        String semiMajorAxisAu,
        String perihelionDistanceAu,
        String aphelionDistanceAu,
        String orbitClassType,
        String orbitClassDescription
) {
}
