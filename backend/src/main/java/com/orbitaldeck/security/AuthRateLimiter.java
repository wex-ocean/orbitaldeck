package com.orbitaldeck.security;

import com.orbitaldeck.config.AuthRateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class AuthRateLimiter {

    private static final int MAX_TRACKED_IPS = 10_000;
    private static final int PRUNE_EVERY_N_CHECKS = 256;

    private final AuthRateLimitProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();
    private final AtomicInteger checkCounter = new AtomicInteger();

    @Autowired
    public AuthRateLimiter(AuthRateLimitProperties properties) {
        this(properties, Clock.systemUTC());
    }

    public AuthRateLimiter(AuthRateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public RateLimitResult tryAcquire(String clientIp) {
        if (!properties.isEnabled()) {
            return RateLimitResult.allowedResult();
        }

        int maxRequests = properties.effectiveMaxRequests();
        long windowSeconds = properties.effectiveWindowSeconds();
        String key = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        Instant now = clock.instant();
        Instant cutoff = now.minusSeconds(windowSeconds);

        if (checkCounter.incrementAndGet() % PRUNE_EVERY_N_CHECKS == 0 || buckets.size() >= MAX_TRACKED_IPS) {
            pruneStaleBuckets(cutoff);
        }

        Deque<Instant> timestamps = buckets.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneExpired(timestamps, cutoff);
            if (timestamps.size() >= maxRequests) {
                Instant oldest = timestamps.peekFirst();
                long retryMillis = oldest == null
                        ? windowSeconds * 1000L
                        : Duration.between(now, oldest.plusSeconds(windowSeconds)).toMillis();
                long retryAfterSeconds = Math.max(1L, (retryMillis + 999L) / 1000L);
                return RateLimitResult.rejected(retryAfterSeconds);
            }
            timestamps.addLast(now);
            return RateLimitResult.allowedResult();
        }
    }

    public void reset() {
        buckets.clear();
        checkCounter.set(0);
    }

    /**
     * Resolves the client IP behind Nginx using the first {@code X-Forwarded-For} entry when present.
     * In production deployments exposed directly to the internet, only trust {@code X-Forwarded-For}
     * when requests are guaranteed to originate from a trusted reverse proxy that overwrites it.
     */
    public static String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            String first = forwardedFor.split(",", 2)[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "unknown" : remoteAddr.trim();
    }

    private void pruneStaleBuckets(Instant cutoff) {
        for (Map.Entry<String, Deque<Instant>> entry : buckets.entrySet()) {
            Deque<Instant> deque = entry.getValue();
            synchronized (deque) {
                pruneExpired(deque, cutoff);
                if (deque.isEmpty()) {
                    buckets.remove(entry.getKey(), deque);
                }
            }
        }

        if (buckets.size() >= MAX_TRACKED_IPS) {
            int excess = buckets.size() - MAX_TRACKED_IPS + 1;
            List<Map.Entry<String, Instant>> oldestEntries = buckets.entrySet().stream()
                    .map(entry -> {
                        Deque<Instant> deque = entry.getValue();
                        synchronized (deque) {
                            Instant last = deque.peekLast();
                            return Map.entry(entry.getKey(), last != null ? last : Instant.EPOCH);
                        }
                    })
                    .sorted(Comparator.comparing(Map.Entry::getValue))
                    .limit(excess)
                    .toList();
            for (Map.Entry<String, Instant> stale : oldestEntries) {
                buckets.remove(stale.getKey());
            }
        }
    }

    private static void pruneExpired(Deque<Instant> deque, Instant cutoff) {
        while (!deque.isEmpty()) {
            Instant head = deque.peekFirst();
            if (head != null && !head.isAfter(cutoff)) {
                deque.pollFirst();
            } else {
                break;
            }
        }
    }

    public record RateLimitResult(boolean allowed, long retryAfterSeconds) {
        public static RateLimitResult allowedResult() {
            return new RateLimitResult(true, 0L);
        }

        public static RateLimitResult rejected(long retryAfterSeconds) {
            return new RateLimitResult(false, Math.max(1L, retryAfterSeconds));
        }
    }
}
