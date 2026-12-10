package com.orbitaldeck.dto;

import java.util.List;

public record AsteroidDetailDto(
        AsteroidSummaryDto summary,
        OrbitalDataDto orbitalData,
        List<CloseApproachDto> closeApproaches
) {
}
