package com.orbitaldeck.service;

import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.client.NasaNeoClient;
import com.orbitaldeck.domain.TelemetrySnapshot;
import com.orbitaldeck.dto.AsteroidSummaryDto;
import com.orbitaldeck.dto.PagedResponse;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import com.orbitaldeck.exception.UpstreamServiceException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NeoWsServiceTest {

    @Mock
    private NasaNeoClient nasaNeoClient;
    @Mock
    private TelemetryCacheHelper cacheHelper;
    @Mock
    private SnapshotService snapshotService;

    private NeoWsService neoWsService;

    @BeforeEach
    void setUp() {
        TelemetryResilienceExecutor resilienceExecutor = new TelemetryResilienceExecutor(
                CircuitBreakerRegistry.ofDefaults(),
                RetryRegistry.ofDefaults(),
                RateLimiterRegistry.ofDefaults()
        );
        neoWsService = new NeoWsService(nasaNeoClient, cacheHelper, resilienceExecutor, snapshotService);
    }

    @Test
    void rejectsRangeLongerThanSevenDays() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 10);

        assertThatThrownBy(() -> neoWsService.getFeed(start, end, false, "missDistance", "asc", 0, 20))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("7 days");
    }

    @Test
    void flattensFiltersSortsAndPaginatesFeed() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 3);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaNeoClient.getFeed("2026-12-01", "2026-12-03")).thenReturn(sampleFeedPayload());

        TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>> envelope =
                neoWsService.getFeed(start, end, true, "diameter", "desc", 0, 1);

        assertThat(envelope.stale()).isFalse();
        PagedResponse<AsteroidSummaryDto> page = envelope.data();
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().getFirst().neoReferenceId()).isEqualTo("2001");
        assertThat(page.content().getFirst().avgDiameterKm()).isEqualTo(1.5);
    }

    @Test
    void fallsBackToPostgresSnapshotWhenUpstreamFails() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 2);
        when(cacheHelper.get(any(), any(), any())).thenReturn(Optional.empty());
        when(nasaNeoClient.getFeed("2026-12-01", "2026-12-02"))
                .thenThrow(new UpstreamServiceException("NASA down", HttpStatus.BAD_GATEWAY));

        TelemetrySnapshot snapshot = new TelemetrySnapshot("NEOWS", start, sampleFeedPayload());
        snapshot.setUpdatedAt(Instant.parse("2026-12-01T12:00:00Z"));
        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.of(snapshot));

        TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>> envelope =
                neoWsService.getFeed(start, end, false, "missDistance", "asc", 0, 10);

        assertThat(envelope.stale()).isTrue();
        assertThat(envelope.fetchedAt()).isEqualTo(Instant.parse("2026-12-01T12:00:00Z"));
        assertThat(envelope.data().totalElements()).isEqualTo(3);
    }

    private static Map<String, Object> sampleFeedPayload() {
        Map<String, Object> neo1 = Map.of(
                "neo_reference_id", "1001",
                "name", "Alpha",
                "is_potentially_hazardous_asteroid", true,
                "estimated_diameter", Map.of("kilometers", Map.of(
                        "estimated_diameter_min", 0.4,
                        "estimated_diameter_max", 0.6
                )),
                "close_approach_data", List.of(Map.of(
                        "close_approach_date", "2026-12-01",
                        "miss_distance", Map.of("kilometers", "500000", "lunar", "1.3")
                ))
        );
        Map<String, Object> neo2 = Map.of(
                "neo_reference_id", "2001",
                "name", "Beta",
                "is_potentially_hazardous_asteroid", true,
                "estimated_diameter", Map.of("kilometers", Map.of(
                        "estimated_diameter_min", 1.0,
                        "estimated_diameter_max", 2.0
                )),
                "close_approach_data", List.of(Map.of(
                        "close_approach_date", "2026-12-02",
                        "miss_distance", Map.of("kilometers", "900000", "lunar", "2.3")
                ))
        );
        Map<String, Object> neo3 = Map.of(
                "neo_reference_id", "3001",
                "name", "Gamma",
                "is_potentially_hazardous_asteroid", false,
                "estimated_diameter", Map.of("kilometers", Map.of(
                        "estimated_diameter_min", 0.1,
                        "estimated_diameter_max", 0.3
                )),
                "close_approach_data", List.of(Map.of(
                        "close_approach_date", "2026-12-02",
                        "miss_distance", Map.of("kilometers", "300000", "lunar", "0.8")
                ))
        );
        return Map.of("near_earth_objects", Map.of(
                "2026-12-01", List.of(neo1),
                "2026-12-02", List.of(neo2, neo3)
        ));
    }
}
