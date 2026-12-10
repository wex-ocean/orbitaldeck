package com.orbitaldeck.dto;

import java.time.Instant;

public record TelemetryEnvelope<T>(
        T data,
        String source,
        Instant fetchedAt,
        boolean stale
) {
}
