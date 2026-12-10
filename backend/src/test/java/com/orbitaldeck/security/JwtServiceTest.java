package com.orbitaldeck.security;

import com.orbitaldeck.config.AppProperties;
import com.orbitaldeck.domain.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        String base64Secret = Base64.getEncoder()
                .encodeToString("orbitaldeck-unit-test-256-bit-secret-key!".getBytes(StandardCharsets.UTF_8));
        AppProperties properties = new AppProperties(
                new AppProperties.Nasa("DEMO_KEY"),
                new AppProperties.Jwt(base64Secret, 3600_000L),
                new AppProperties.Mars("fallback"),
                new AppProperties.Cors(List.of("http://localhost:4200"))
        );
        jwtService = new JwtService(properties);
    }

    @Test
    void generatesAndValidatesTokenWithExpectedClaims() {
        UUID userId = UUID.randomUUID();
        AppUser user = new AppUser("commander@orbitaldeck.space", "hashed-password", "Commander");
        user.setId(userId);

        String token = jwtService.generateToken(user);

        assertThat(jwtService.isTokenValid(token)).isTrue();
        assertThat(jwtService.extractUserId(token)).isEqualTo(userId);
        assertThat(jwtService.extractEmail(token)).isEqualTo("commander@orbitaldeck.space");

        OrbitalUserPrincipal principal = jwtService.extractPrincipal(token);
        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.email()).isEqualTo("commander@orbitaldeck.space");
        assertThat(principal.displayName()).isEqualTo("Commander");
    }

    @Test
    void rejectsTamperedToken() {
        AppUser user = new AppUser("pilot@orbitaldeck.space", "hashed-password", "Pilot");
        user.setId(UUID.randomUUID());

        String token = jwtService.generateToken(user);
        String tamperedToken = token.substring(0, token.length() - 2) + "xx";

        assertThat(jwtService.isTokenValid(tamperedToken)).isFalse();
    }
}
