package com.orbitaldeck.auth;

import java.time.Instant;
import java.util.UUID;

public record UserProfileDto(
        UUID userId,
        String email,
        String displayName,
        Instant createdAt
) {
}
