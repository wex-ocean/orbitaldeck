package com.orbitaldeck.security;

import java.util.UUID;

public record OrbitalUserPrincipal(
        UUID userId,
        String email,
        String displayName
) {
}
