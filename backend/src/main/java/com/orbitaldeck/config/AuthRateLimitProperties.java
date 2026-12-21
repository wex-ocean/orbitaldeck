package com.orbitaldeck.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.auth.rate-limit")
public record AuthRateLimitProperties(
        Boolean enabled,
        Integer maxRequests,
        Long windowSeconds
) {
    public boolean isEnabled() {
        return enabled == null || enabled;
    }

    public int effectiveMaxRequests() {
        return (maxRequests != null && maxRequests > 0) ? maxRequests : 10;
    }

    public long effectiveWindowSeconds() {
        return (windowSeconds != null && windowSeconds > 0) ? windowSeconds : 60L;
    }
}
