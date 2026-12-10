package com.orbitaldeck.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Nasa nasa,
        Jwt jwt,
        Mars mars,
        Cors cors
) {
    public record Nasa(String apiKey) {
    }

    public record Jwt(String secret, long expirationMs) {
    }

    public record Mars(String provider) {
    }

    public record Cors(List<String> allowedOrigins) {
    }
}
