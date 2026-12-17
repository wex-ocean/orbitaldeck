package com.orbitaldeck.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

public record TelemetryEnvelope<T>(
        T data,
        String source,
        Instant fetchedAt,
        boolean stale,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> warnings
) {

    public TelemetryEnvelope(T data, String source, Instant fetchedAt, boolean stale) {
        this(data, source, fetchedAt, stale, null);
    }
}
