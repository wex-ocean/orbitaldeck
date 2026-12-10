package com.orbitaldeck.dto;

import java.util.List;

public record EonetEventPropertiesDto(
        String id,
        String title,
        String description,
        String link,
        String closed,
        String status,
        String date,
        Double magnitudeValue,
        String magnitudeUnit,
        List<EonetCategoryDto> categories
) {
}
