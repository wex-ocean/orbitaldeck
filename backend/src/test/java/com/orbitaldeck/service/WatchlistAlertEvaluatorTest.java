package com.orbitaldeck.service;

import com.orbitaldeck.domain.AlertSeverity;
import com.orbitaldeck.domain.AlertType;
import com.orbitaldeck.domain.AppUser;
import com.orbitaldeck.domain.TelemetrySnapshot;
import com.orbitaldeck.domain.WatchedEonetEvent;
import com.orbitaldeck.domain.WatchlistAlert;
import com.orbitaldeck.domain.WatchlistAsteroid;
import com.orbitaldeck.repository.WatchedEonetEventRepository;
import com.orbitaldeck.repository.WatchlistAlertRepository;
import com.orbitaldeck.repository.WatchlistAsteroidRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WatchlistAlertEvaluatorTest {

    @Mock
    private SnapshotService snapshotService;
    @Mock
    private WatchlistAsteroidRepository watchlistAsteroidRepository;
    @Mock
    private WatchedEonetEventRepository watchedEonetEventRepository;
    @Mock
    private WatchlistAlertRepository watchlistAlertRepository;

    private WatchlistAlertEvaluator evaluator;
    private AppUser user;

    @BeforeEach
    void setUp() {
        evaluator = new WatchlistAlertEvaluator(
                snapshotService,
                watchlistAsteroidRepository,
                watchedEonetEventRepository,
                watchlistAlertRepository,
                TransactionOperations.withoutTransaction()
        );
        user = new AppUser("observer@orbitaldeck.space", "hash", "Observer");
        user.setId(UUID.randomUUID());
        lenient().when(watchlistAlertRepository.save(any(WatchlistAlert.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void emitsWarningProximityAndCriticalHazardousAlertsFromNeoWsSnapshot() {
        WatchlistAsteroid watch = new WatchlistAsteroid(
                user,
                "3542519",
                "(2010 PK9)",
                new BigDecimal("10.0000"),
                true
        );
        watch.setId(UUID.randomUUID());

        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.of(neoSnapshot(
                LocalDate.of(2026, 12, 21),
                "3542519",
                "(2010 PK9)",
                "2026-12-22",
                "4.25",
                true
        )));
        when(snapshotService.findLatestSnapshot("EONET")).thenReturn(Optional.empty());
        when(watchlistAsteroidRepository.findAllWithUser()).thenReturn(List.of(watch));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(eq(user.getId()), any())).thenReturn(false);

        int created = evaluator.evaluateLatestSnapshots();

        assertThat(created).isEqualTo(2);
        ArgumentCaptor<WatchlistAlert> captor = ArgumentCaptor.forClass(WatchlistAlert.class);
        verify(watchlistAlertRepository, times(2)).save(captor.capture());

        List<WatchlistAlert> saved = captor.getAllValues();
        assertThat(saved)
                .anySatisfy(alert -> {
                    assertThat(alert.getAlertType()).isEqualTo(AlertType.ASTEROID_PROXIMITY);
                    assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.WARNING);
                    assertThat(alert.getObservedValue()).isEqualTo("4.25 LD");
                    assertThat(alert.getThresholdValue()).isEqualTo("10.00 LD");
                    assertThat(alert.getDedupeKey()).isEqualTo("neo:3542519:prox:2026-12-22:10");
                })
                .anySatisfy(alert -> {
                    assertThat(alert.getAlertType()).isEqualTo(AlertType.ASTEROID_HAZARDOUS);
                    assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.CRITICAL);
                    assertThat(alert.getDedupeKey()).isEqualTo("neo:3542519:haz:2026-12-22");
                });
    }

    @Test
    void marksSubLunarProximityCriticalAndRespectsHazardousToggleOff() {
        WatchlistAsteroid watch = new WatchlistAsteroid(
                user,
                "99942",
                "Apophis",
                new BigDecimal("5.0000"),
                false
        );
        watch.setId(UUID.randomUUID());

        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.of(neoSnapshot(
                LocalDate.of(2026, 12, 21),
                "99942",
                "Apophis",
                "2026-12-23",
                "0.85",
                true
        )));
        when(snapshotService.findLatestSnapshot("EONET")).thenReturn(Optional.empty());
        when(watchlistAsteroidRepository.findAllWithUser()).thenReturn(List.of(watch));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(user.getId(), "neo:99942:prox:2026-12-23:5"))
                .thenReturn(false);

        int created = evaluator.evaluateLatestSnapshots();

        assertThat(created).isEqualTo(1);
        ArgumentCaptor<WatchlistAlert> captor = ArgumentCaptor.forClass(WatchlistAlert.class);
        verify(watchlistAlertRepository).save(captor.capture());
        assertThat(captor.getValue().getAlertType()).isEqualTo(AlertType.ASTEROID_PROXIMITY);
        assertThat(captor.getValue().getSeverity()).isEqualTo(AlertSeverity.CRITICAL);
        assertThat(captor.getValue().getObservedValue()).isEqualTo("0.85 LD");
    }

    @Test
    void skipsDuplicateAlertsIdempotently() {
        WatchlistAsteroid watch = new WatchlistAsteroid(
                user,
                "3542519",
                "(2010 PK9)",
                new BigDecimal("10.0000"),
                true
        );
        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.of(neoSnapshot(
                LocalDate.of(2026, 12, 21),
                "3542519",
                "(2010 PK9)",
                "2026-12-22",
                "4.25",
                true
        )));
        when(snapshotService.findLatestSnapshot("EONET")).thenReturn(Optional.empty());
        when(watchlistAsteroidRepository.findAllWithUser()).thenReturn(List.of(watch));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(eq(user.getId()), any())).thenReturn(true);

        int created = evaluator.evaluateLatestSnapshots();

        assertThat(created).isZero();
        verify(watchlistAlertRepository, never()).save(any());
    }

    @Test
    void emitsEonetStatusChangeAlertAndUpdatesLastSeenStatus() {
        WatchedEonetEvent watched = new WatchedEonetEvent(
                user,
                "EONET_2736",
                "Iceberg B22A",
                "seaLakeIce",
                "open"
        );
        watched.setId(UUID.randomUUID());

        TelemetrySnapshot eonetSnapshot = new TelemetrySnapshot(
                "EONET",
                LocalDate.of(2026, 12, 21),
                Map.of(
                        "type", "FeatureCollection",
                        "features", List.of(
                                Map.of(
                                        "type", "Feature",
                                        "properties", Map.of(
                                                "id", "EONET_2736",
                                                "title", "Iceberg B22A",
                                                "closed", "2026-12-21T12:00:00Z",
                                                "geometryDates", List.of("2026-12-18 00:00:00", "2026-12-21 12:00:00")
                                        )
                                )
                        )
                )
        );

        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.empty());
        when(snapshotService.findLatestSnapshot("EONET")).thenReturn(Optional.of(eonetSnapshot));
        when(watchedEonetEventRepository.findAllWithUser()).thenReturn(List.of(watched));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(
                user.getId(), "eonet:EONET_2736:closed:2026-12-21"
        )).thenReturn(false);

        int created = evaluator.evaluateLatestSnapshots();

        assertThat(created).isEqualTo(1);
        assertThat(watched.getLastSeenStatus()).isEqualTo("closed");
        verify(watchedEonetEventRepository).save(watched);

        ArgumentCaptor<WatchlistAlert> captor = ArgumentCaptor.forClass(WatchlistAlert.class);
        verify(watchlistAlertRepository).save(captor.capture());
        WatchlistAlert alert = captor.getValue();
        assertThat(alert.getAlertType()).isEqualTo(AlertType.EONET_STATUS_CHANGE);
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.INFO);
        assertThat(alert.getObservedValue()).isEqualTo("closed");
        assertThat(alert.getThresholdValue()).isEqualTo("open");
    }

    @Test
    void isolatesErrorsPerWatchlistRowSoOtherUsersStillEvaluate() {
        WatchlistAsteroid broken = new WatchlistAsteroid(
                user,
                "3542519",
                "Broken",
                new BigDecimal("10.0000"),
                false
        );
        broken.setId(UUID.randomUUID());

        AppUser secondUser = new AppUser("beta@orbitaldeck.space", "hash", "Beta");
        secondUser.setId(UUID.randomUUID());
        WatchlistAsteroid healthy = new WatchlistAsteroid(
                secondUser,
                "3542519",
                "(2010 PK9)",
                new BigDecimal("10.0000"),
                false
        );
        healthy.setId(UUID.randomUUID());

        when(snapshotService.findLatestSnapshot("NEOWS")).thenReturn(Optional.of(neoSnapshot(
                LocalDate.of(2026, 12, 21),
                "3542519",
                "(2010 PK9)",
                "2026-12-22",
                "4.25",
                false
        )));
        when(snapshotService.findLatestSnapshot("EONET")).thenReturn(Optional.empty());
        when(watchlistAsteroidRepository.findAllWithUser()).thenReturn(List.of(broken, healthy));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(eq(user.getId()), any()))
                .thenThrow(new RuntimeException("Simulated DB error"));
        when(watchlistAlertRepository.existsByUserIdAndDedupeKey(eq(secondUser.getId()), any()))
                .thenReturn(false);

        int created = evaluator.evaluateLatestSnapshots();

        assertThat(created).isEqualTo(1);
        verify(watchlistAlertRepository, times(1)).save(any(WatchlistAlert.class));
    }

    private static TelemetrySnapshot neoSnapshot(
            LocalDate snapshotDate,
            String neoRefId,
            String name,
            String closeApproachDate,
            String lunarDistance,
            boolean hazardous
    ) {
        return new TelemetrySnapshot(
                "NEOWS",
                snapshotDate,
                Map.of(
                        "near_earth_objects", Map.of(
                                closeApproachDate, List.of(
                                        Map.of(
                                                "neo_reference_id", neoRefId,
                                                "name", name,
                                                "is_potentially_hazardous_asteroid", hazardous,
                                                "close_approach_data", List.of(
                                                        Map.of(
                                                                "close_approach_date", closeApproachDate,
                                                                "orbiting_body", "Earth",
                                                                "miss_distance", Map.of("lunar", lunarDistance)
                                                        )
                                                )
                                        )
                                )
                        )
                )
        );
    }
}
