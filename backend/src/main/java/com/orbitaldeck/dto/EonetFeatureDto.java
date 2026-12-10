package com.orbitaldeck.dto;

public record EonetFeatureDto(
        String type,
        EonetGeometryDto geometry,
        EonetEventPropertiesDto properties
) {
}
