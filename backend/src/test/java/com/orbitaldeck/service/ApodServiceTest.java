package com.orbitaldeck.service;

import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.client.NasaApodClient;
import com.orbitaldeck.dto.ApodDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApodServiceTest {

    @Mock
    private NasaApodClient nasaApodClient;
    @Mock
    private TelemetryCacheHelper cacheHelper;
    @Mock
    private SnapshotService snapshotService;

    private ApodService apodService;

    @BeforeEach
    void setUp() {
        TelemetryResilienceExecutor resilienceExecutor = new TelemetryResilienceExecutor(
                CircuitBreakerRegistry.ofDefaults(),
                RetryRegistry.ofDefaults(),
                RateLimiterRegistry.ofDefaults()
        );
        apodService = new ApodService(nasaApodClient, cacheHelper, resilienceExecutor, snapshotService);
    }

    @Test
    void rejectsCombinedDateAndCountWithBadRequestException() {
        LocalDate date = LocalDate.of(2026, 12, 1);

        assertThatThrownBy(() -> apodService.getApod(date, 3))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("cannot be combined");
    }

    @Test
    void defaultsMissingCopyrightToPublicDomainNasa() {
        LocalDate date = LocalDate.of(2026, 12, 1);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaApodClient.getApodByDate("2026-12-01")).thenReturn(Map.of(
                "date", "2026-12-01",
                "title", "Carina Nebula",
                "explanation", "Deep field view.",
                "media_type", "image",
                "url", "https://apod.nasa.gov/image.jpg"
        ));

        TelemetryEnvelope<List<ApodDto>> envelope = apodService.getApod(date, null);

        assertThat(envelope.stale()).isFalse();
        assertThat(envelope.source()).isEqualTo("APOD");
        assertThat(envelope.data()).hasSize(1);
        assertThat(envelope.data().getFirst().copyright()).isEqualTo("Public Domain (NASA)");
        verify(snapshotService).saveSnapshot(any(), any(), any());
    }
}
