package com.orbitaldeck.dto;

import java.util.List;

public record EonetFeatureCollectionDto(
        String type,
        List<EonetFeatureDto> features
) {
}
