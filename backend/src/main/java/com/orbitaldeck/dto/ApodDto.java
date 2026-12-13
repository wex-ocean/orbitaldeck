package com.orbitaldeck.dto;

import java.time.LocalDate;

public record ApodDto(
        LocalDate date,
        String title,
        String explanation,
        String mediaType,
        String url,
        String hdUrl,
        String copyright,
        String serviceVersion
) {
}
