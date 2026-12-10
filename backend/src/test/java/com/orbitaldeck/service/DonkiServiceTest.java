package com.orbitaldeck.service;

import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.client.NasaDonkiClient;
import com.orbitaldeck.dto.SpaceWeatherEventDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DonkiServiceTest {

    @Mock
    private NasaDonkiClient nasaDonkiClient;
    @Mock
    private TelemetryCacheHelper cacheHelper;
    @Mock
    private SnapshotService snapshotService;

    private DonkiService donkiService;

    @BeforeEach
    void setUp() {
        TelemetryResilienceExecutor resilienceExecutor = new TelemetryResilienceExecutor(
                CircuitBreakerRegistry.ofDefaults(),
                RetryRegistry.ofDefaults(),
                RateLimiterRegistry.ofDefaults()
        );
        donkiService = new DonkiService(nasaDonkiClient, cacheHelper, resilienceExecutor, snapshotService);
    }

    @Test
    void fansOutConcurrentDonkiCallsAndNormalizesEvents() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 5);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());

        when(nasaDonkiClient.getSolarFlares("2026-12-01", "2026-12-05")).thenReturn(List.of(Map.of(
                "flrID", "FLR-001",
                "peakTime", "2026-12-04T10:00Z",
                "endTime", "2026-12-04T10:30Z",
                "classType", "X1.5",
                "sourceLocation", "N15W30",
                "activeRegionNum", 13900,
                "linkedEvents", List.of(Map.of("activityID", "CME-001"))
        )));
        when(nasaDonkiClient.getCoronalMassEjections("2026-12-01", "2026-12-05")).thenReturn(List.of(Map.of(
                "activityID", "CME-001",
                "startTime", "2026-12-04T11:00Z",
                "sourceLocation", "N15W30",
                "activeRegionNum", 13900
        )));
        when(nasaDonkiClient.getGeomagneticStorms("2026-12-01", "2026-12-05")).thenReturn(List.of(Map.of(
                "gstID", "GST-001",
                "startTime", "2026-12-05T02:00Z",
                "allKpIndex", List.of(Map.of("kpIndex", 6.33))
        )));

        TelemetryEnvelope<List<SpaceWeatherEventDto>> envelope = donkiService.getSpaceWeather(start, end);

        assertThat(envelope.stale()).isFalse();
        assertThat(envelope.source()).isEqualTo("DONKI");
        assertThat(envelope.data()).hasSize(3);
        assertThat(envelope.data().get(0).type()).isEqualTo("GST");
        assertThat(envelope.data().get(0).classType()).isEqualTo("Kp 6.33");
        assertThat(envelope.data().get(1).type()).isEqualTo("CME");
        assertThat(envelope.data().get(2).type()).isEqualTo("FLR");
        assertThat(envelope.data().get(2).linkedEvents()).containsExactly("CME-001");

        verify(snapshotService).saveSnapshot(any(), any(), any());
    }
}
