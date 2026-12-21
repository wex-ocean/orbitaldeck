package com.orbitaldeck.cache;

import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

@Component
public class TelemetryResilienceExecutor {

    private static final Logger log = LoggerFactory.getLogger(TelemetryResilienceExecutor.class);
    private static final String NASA_RATE_LIMITER = "nasaApi";
    private static final String UPSTREAM_RETRY = "upstreamTransient";
    private static final String EONET_CIRCUIT_BREAKER = "eonet";

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;
    private final RateLimiterRegistry rateLimiterRegistry;

    public TelemetryResilienceExecutor(
            CircuitBreakerRegistry circuitBreakerRegistry,
            RetryRegistry retryRegistry,
            RateLimiterRegistry rateLimiterRegistry
    ) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.retryRegistry = retryRegistry;
        this.rateLimiterRegistry = rateLimiterRegistry;
    }

    public <T> ResilientResult<T> executeNasaCall(
            String circuitBreakerName,
            Supplier<T> liveSupplier,
            Supplier<Optional<SnapshotFallback<T>>> fallbackSupplier
    ) {
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(circuitBreakerName);
        Retry retry = retryRegistry.retry(UPSTREAM_RETRY);
        RateLimiter rateLimiter = rateLimiterRegistry.rateLimiter(NASA_RATE_LIMITER);

        Supplier<T> guarded = CircuitBreaker.decorateSupplier(
                circuitBreaker,
                Retry.decorateSupplier(
                        retry,
                        RateLimiter.decorateSupplier(rateLimiter, liveSupplier)
                )
        );

        return executeWithFallback(circuitBreakerName, guarded, fallbackSupplier);
    }

    public <T> ResilientResult<T> executeNasaFanOutCall(
            String circuitBreakerName,
            Supplier<T> fanOutSupplier,
            Supplier<Optional<SnapshotFallback<T>>> fallbackSupplier
    ) {
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(circuitBreakerName);
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(circuitBreaker, fanOutSupplier);
        return executeWithFallback(circuitBreakerName, guarded, fallbackSupplier);
    }

    public <T> ResilientResult<T> executePublicUpstreamCall(
            String circuitBreakerName,
            Supplier<T> liveSupplier,
            Supplier<Optional<SnapshotFallback<T>>> fallbackSupplier
    ) {
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(circuitBreakerName);
        Retry retry = retryRegistry.retry(UPSTREAM_RETRY);

        Supplier<T> guarded = CircuitBreaker.decorateSupplier(
                circuitBreaker,
                Retry.decorateSupplier(retry, liveSupplier)
        );

        return executeWithFallback(circuitBreakerName, guarded, fallbackSupplier);
    }

    public <T> T runWithUpstreamRetry(Supplier<T> call) {
        Retry retry = retryRegistry.retry(UPSTREAM_RETRY);
        return Retry.decorateSupplier(retry, call).get();
    }

    public <T> T runNasaRateLimitedWithRetry(Supplier<T> call) {
        Retry retry = retryRegistry.retry(UPSTREAM_RETRY);
        RateLimiter rateLimiter = rateLimiterRegistry.rateLimiter(NASA_RATE_LIMITER);
        return Retry.decorateSupplier(retry, RateLimiter.decorateSupplier(rateLimiter, call)).get();
    }

    public <T> ResilientResult<T> executeEonetCall(
            Supplier<T> liveSupplier,
            Supplier<Optional<SnapshotFallback<T>>> fallbackSupplier
    ) {
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(EONET_CIRCUIT_BREAKER);
        Retry retry = retryRegistry.retry(UPSTREAM_RETRY);

        Supplier<T> guarded = CircuitBreaker.decorateSupplier(
                circuitBreaker,
                Retry.decorateSupplier(retry, liveSupplier)
        );

        return executeWithFallback(EONET_CIRCUIT_BREAKER, guarded, fallbackSupplier);
    }

    private <T> ResilientResult<T> executeWithFallback(
            String targetName,
            Supplier<T> guarded,
            Supplier<Optional<SnapshotFallback<T>>> fallbackSupplier
    ) {
        try {
            T result = guarded.get();
            return new ResilientResult<>(result, false, Instant.now());
        } catch (CallNotPermittedException
                 | RequestNotPermitted
                 | UpstreamRateLimitException
                 | UpstreamServiceException
                 | RestClientException ex) {
            if (ex instanceof HttpClientErrorException
                    && !(ex instanceof HttpClientErrorException.TooManyRequests)) {
                throw ex;
            }
            String detail = ex.getMessage();
            if (detail != null && detail.endsWith(".")) {
                detail = detail.substring(0, detail.length() - 1);
            }
            log.warn("Upstream telemetry failure for {}: {}. Checking PostgreSQL snapshot fallback.",
                    targetName, detail);
            Optional<SnapshotFallback<T>> fallback = fallbackSupplier.get();
            if (fallback.isPresent()) {
                SnapshotFallback<T> snapshot = fallback.get();
                return new ResilientResult<>(snapshot.value(), true, snapshot.updatedAt());
            }
            throw ex;
        }
    }

    public record ResilientResult<T>(T value, boolean stale, Instant fetchedAt) {
    }

    public record SnapshotFallback<T>(T value, Instant updatedAt) {
    }
}
