package com.orbitaldeck.dto;

import java.time.Instant;
import java.util.UUID;

public record WatchedEventDto(
        UUID id,
        String eonetEventId,
        String title,
        String categoryId,
        String lastSeenStatus,
        Instant createdAt
) {
}
