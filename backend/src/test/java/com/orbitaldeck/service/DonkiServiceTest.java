package com.orbitaldeck.service;

import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.client.NasaDonkiClient;
import com.orbitaldeck.dto.SpaceWeatherEventDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.UpstreamServiceException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
        assertThat(envelope.warnings()).isEmpty();
        assertThat(envelope.source()).isEqualTo("DONKI");
        assertThat(envelope.data()).hasSize(3);
        assertThat(envelope.data().get(0).type()).isEqualTo("GST");
        assertThat(envelope.data().get(0).classType()).isEqualTo("Kp 6.33");
        assertThat(envelope.data().get(1).type()).isEqualTo("CME");
        assertThat(envelope.data().get(2).type()).isEqualTo("FLR");
        assertThat(envelope.data().get(2).linkedEvents()).containsExactly("CME-001");

        verify(snapshotService).saveSnapshot(any(), any(), any());
    }

    @Test
    void marksEnvelopeStaleWithWarningsAndExtractsCmeAnalysisOnPartialFailure() {
        LocalDate start = LocalDate.of(2026, 12, 10);
        LocalDate end = LocalDate.of(2026, 12, 17);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(snapshotService.findLatestSnapshot("DONKI")).thenReturn(Optional.of(
                new com.orbitaldeck.domain.TelemetrySnapshot()
        ));

        when(nasaDonkiClient.getSolarFlares("2026-12-10", "2026-12-17")).thenThrow(
                HttpClientErrorException.create(
                        HttpStatus.NOT_FOUND,
                        "Not Found",
                        HttpHeaders.EMPTY,
                        "{\"status\":404}".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                )
        );
        when(nasaDonkiClient.getCoronalMassEjections("2026-12-10", "2026-12-17")).thenReturn(List.of(Map.of(
                "activityID", "2026-12-10T05:53:00-CME-001",
                "startTime", "2026-12-10T05:53Z",
                "sourceLocation", "",
                "cmeAnalyses", List.of(
                        Map.of("isMostAccurate", false, "speed", 310.0, "halfAngle", 12.0, "type", "C"),
                        Map.of("isMostAccurate", true, "speed", 460.0, "halfAngle", 18.0, "type", "S")
                )
        )));
        when(nasaDonkiClient.getGeomagneticStorms("2026-12-10", "2026-12-17")).thenReturn(List.of());

        TelemetryEnvelope<List<SpaceWeatherEventDto>> envelope = donkiService.getSpaceWeather(start, end);

        assertThat(envelope.stale()).isTrue();
        assertThat(envelope.warnings()).hasSize(1);
        assertThat(envelope.warnings().getFirst()).contains("FLR");
        assertThat(envelope.data()).hasSize(1);

        SpaceWeatherEventDto cme = envelope.data().getFirst();
        assertThat(cme.type()).isEqualTo("CME");
        assertThat(cme.sourceLocation()).isNull();
        assertThat(cme.cmeSpeedKms()).isEqualTo(460.0);
        assertThat(cme.cmeHalfAngleDeg()).isEqualTo(18.0);
        assertThat(cme.cmeType()).isEqualTo("S");

        verify(snapshotService, never()).saveSnapshot(any(), any(), any());
    }

    @Test
    void returnsStaleFalseWhenStreamsReturnEmptyArrays() {
        LocalDate start = LocalDate.of(2026, 12, 10);
        LocalDate end = LocalDate.of(2026, 12, 17);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());

        when(nasaDonkiClient.getSolarFlares("2026-12-10", "2026-12-17")).thenReturn(List.of());
        when(nasaDonkiClient.getCoronalMassEjections("2026-12-10", "2026-12-17")).thenReturn(List.of());
        when(nasaDonkiClient.getGeomagneticStorms("2026-12-10", "2026-12-17")).thenReturn(List.of());

        TelemetryEnvelope<List<SpaceWeatherEventDto>> envelope = donkiService.getSpaceWeather(start, end);

        assertThat(envelope.stale()).isFalse();
        assertThat(envelope.warnings()).isEmpty();
        assertThat(envelope.data()).isEmpty();
    }

    @Test
    void throwsWhenAllDonkiStreamsFailAndNoSnapshotExists() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 5);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(snapshotService.findLatestSnapshot("DONKI")).thenReturn(Optional.empty());

        UpstreamServiceException upstream503 =
                new UpstreamServiceException("503", HttpStatus.SERVICE_UNAVAILABLE);
        when(nasaDonkiClient.getSolarFlares("2026-12-01", "2026-12-05")).thenThrow(upstream503);
        when(nasaDonkiClient.getCoronalMassEjections("2026-12-01", "2026-12-05")).thenThrow(upstream503);
        when(nasaDonkiClient.getGeomagneticStorms("2026-12-01", "2026-12-05")).thenThrow(upstream503);

        assertThatThrownBy(() -> donkiService.getSpaceWeather(start, end))
                .isInstanceOf(UpstreamServiceException.class);
    }
}
