package com.orbitaldeck.service;

import com.orbitaldeck.domain.AlertSeverity;
import com.orbitaldeck.domain.AlertType;
import com.orbitaldeck.domain.TelemetrySnapshot;
import com.orbitaldeck.domain.WatchedEonetEvent;
import com.orbitaldeck.domain.WatchlistAlert;
import com.orbitaldeck.domain.WatchlistAsteroid;
import com.orbitaldeck.repository.WatchedEonetEventRepository;
import com.orbitaldeck.repository.WatchlistAlertRepository;
import com.orbitaldeck.repository.WatchlistAsteroidRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class WatchlistAlertEvaluator {

    private static final Logger log = LoggerFactory.getLogger(WatchlistAlertEvaluator.class);
    private static final String SOURCE_NEOWS = "NEOWS";
    private static final String SOURCE_EONET = "EONET";

    private final SnapshotService snapshotService;
    private final WatchlistAsteroidRepository watchlistAsteroidRepository;
    private final WatchedEonetEventRepository watchedEonetEventRepository;
    private final WatchlistAlertRepository watchlistAlertRepository;
    private final TransactionOperations transactionOperations;

    @Autowired
    public WatchlistAlertEvaluator(
            SnapshotService snapshotService,
            WatchlistAsteroidRepository watchlistAsteroidRepository,
            WatchedEonetEventRepository watchedEonetEventRepository,
            WatchlistAlertRepository watchlistAlertRepository,
            PlatformTransactionManager transactionManager
    ) {
        this(
                snapshotService,
                watchlistAsteroidRepository,
                watchedEonetEventRepository,
                watchlistAlertRepository,
                new TransactionTemplate(transactionManager)
        );
    }

    public WatchlistAlertEvaluator(
            SnapshotService snapshotService,
            WatchlistAsteroidRepository watchlistAsteroidRepository,
            WatchedEonetEventRepository watchedEonetEventRepository,
            WatchlistAlertRepository watchlistAlertRepository,
            TransactionOperations transactionOperations
    ) {
        this.snapshotService = snapshotService;
        this.watchlistAsteroidRepository = watchlistAsteroidRepository;
        this.watchedEonetEventRepository = watchedEonetEventRepository;
        this.watchlistAlertRepository = watchlistAlertRepository;
        this.transactionOperations = transactionOperations;
    }

    public int evaluateLatestSnapshots() {
        int created = 0;
        created += evaluateNeoWsSnapshot();
        created += evaluateEonetSnapshot();
        log.debug("Watchlist alert evaluation complete: {} new alert(s) created", created);
        return created;
    }

    private int evaluateNeoWsSnapshot() {
        Optional<TelemetrySnapshot> snapshotOpt = snapshotService.findLatestSnapshot(SOURCE_NEOWS);
        if (snapshotOpt.isEmpty() || snapshotOpt.get().getPayload() == null) {
            return 0;
        }

        TelemetrySnapshot snapshot = snapshotOpt.get();
        Map<String, List<NeoObservation>> byNeoRef = indexNeoWsObservations(snapshot.getPayload());
        if (byNeoRef.isEmpty()) {
            return 0;
        }

        List<WatchlistAsteroid> watchedAsteroids = watchlistAsteroidRepository.findAllWithUser();
        AtomicInteger createdCount = new AtomicInteger();

        for (WatchlistAsteroid watch : watchedAsteroids) {
            List<NeoObservation> observations = byNeoRef.get(watch.getNeoReferenceId());
            if (observations == null || observations.isEmpty()) {
                continue;
            }
            try {
                transactionOperations.executeWithoutResult(status -> {
                    for (NeoObservation obs : observations) {
                        createdCount.addAndGet(evaluateAsteroidObservation(watch, obs));
                    }
                });
            } catch (RuntimeException ex) {
                log.warn(
                        "Failed to evaluate asteroid watchlist item {} (neo={}): {}",
                        watch.getId(),
                        watch.getNeoReferenceId(),
                        ex.getMessage()
                );
            }
        }

        return createdCount.get();
    }

    private int evaluateAsteroidObservation(WatchlistAsteroid watch, NeoObservation obs) {
        int created = 0;
        UUID userId = watch.getUser().getId();
        BigDecimal threshold = watch.getAlertThresholdLunarDist();
        String approachDate = obs.closeApproachDate() != null ? obs.closeApproachDate().toString() : "unknown";
        String displayName = (obs.name() != null && !obs.name().isBlank()) ? obs.name() : watch.getAsteroidName();

        if (obs.lunarDistance() != null
                && threshold != null
                && obs.lunarDistance().compareTo(threshold) <= 0) {
            String thresholdKey = threshold.stripTrailingZeros().toPlainString();
            String dedupeKey = "neo:" + watch.getNeoReferenceId() + ":prox:" + approachDate + ":" + thresholdKey;
            if (!watchlistAlertRepository.existsByUserIdAndDedupeKey(userId, dedupeKey)) {
                AlertSeverity severity = obs.lunarDistance().compareTo(BigDecimal.ONE) <= 0
                        ? AlertSeverity.CRITICAL
                        : AlertSeverity.WARNING;
                String observedFormatted = formatLunarDistance(obs.lunarDistance());
                String thresholdFormatted = formatLunarDistance(threshold);
                String message = String.format(
                        Locale.ROOT,
                        "%s (%s) passes Earth at %s on %s (threshold: %s).",
                        displayName,
                        watch.getNeoReferenceId(),
                        observedFormatted,
                        approachDate,
                        thresholdFormatted
                );
                watchlistAlertRepository.save(new WatchlistAlert(
                        watch.getUser(),
                        AlertType.ASTEROID_PROXIMITY,
                        severity,
                        watch.getNeoReferenceId(),
                        "Close approach: " + displayName,
                        message,
                        observedFormatted,
                        thresholdFormatted,
                        dedupeKey
                ));
                created++;
            }
        }

        if (obs.hazardous() && watch.isNotifyOnHazardous()) {
            String dedupeKey = "neo:" + watch.getNeoReferenceId() + ":haz:" + approachDate;
            if (!watchlistAlertRepository.existsByUserIdAndDedupeKey(userId, dedupeKey)) {
                String observedFormatted = obs.lunarDistance() != null
                        ? formatLunarDistance(obs.lunarDistance())
                        : "Hazardous";
                String message = String.format(
                        Locale.ROOT,
                        "%s (%s) is flagged potentially hazardous for its %s approach at %s.",
                        displayName,
                        watch.getNeoReferenceId(),
                        approachDate,
                        observedFormatted
                );
                watchlistAlertRepository.save(new WatchlistAlert(
                        watch.getUser(),
                        AlertType.ASTEROID_HAZARDOUS,
                        AlertSeverity.CRITICAL,
                        watch.getNeoReferenceId(),
                        "Hazardous asteroid: " + displayName,
                        message,
                        observedFormatted,
                        "Potentially Hazardous",
                        dedupeKey
                ));
                created++;
            }
        }

        return created;
    }

    private int evaluateEonetSnapshot() {
        Optional<TelemetrySnapshot> snapshotOpt = snapshotService.findLatestSnapshot(SOURCE_EONET);
        if (snapshotOpt.isEmpty() || snapshotOpt.get().getPayload() == null) {
            return 0;
        }

        TelemetrySnapshot snapshot = snapshotOpt.get();
        String snapshotDate = snapshot.getSnapshotDate() != null
                ? snapshot.getSnapshotDate().toString()
                : LocalDate.now().toString();
        Map<String, EonetObservation> byEventId = indexEonetObservations(snapshot.getPayload());
        if (byEventId.isEmpty()) {
            return 0;
        }

        List<WatchedEonetEvent> watchedEvents = watchedEonetEventRepository.findAllWithUser();
        AtomicInteger createdCount = new AtomicInteger();

        for (WatchedEonetEvent watched : watchedEvents) {
            EonetObservation obs = byEventId.get(watched.getEonetEventId());
            if (obs == null) {
                continue;
            }
            try {
                transactionOperations.executeWithoutResult(status -> {
                    String previousStatus = NasaPayloadMapper.asNonBlankString(watched.getLastSeenStatus(), "open")
                            .toLowerCase(Locale.ROOT);
                    String currentStatus = obs.status();
                    if (currentStatus.equalsIgnoreCase(previousStatus)) {
                        return;
                    }

                    UUID userId = watched.getUser().getId();
                    String dedupeKey = "eonet:" + watched.getEonetEventId() + ":" + currentStatus + ":" + snapshotDate;
                    if (!watchlistAlertRepository.existsByUserIdAndDedupeKey(userId, dedupeKey)) {
                        AlertSeverity severity = "closed".equalsIgnoreCase(currentStatus)
                                ? AlertSeverity.INFO
                                : AlertSeverity.WARNING;
                        String displayTitle = (obs.title() != null && !obs.title().isBlank())
                                ? obs.title()
                                : watched.getTitle();
                        String message = String.format(
                                Locale.ROOT,
                                "Earth event '%s' (%s) changed status from %s to %s.",
                                displayTitle,
                                watched.getEonetEventId(),
                                previousStatus,
                                currentStatus
                        );
                        watchlistAlertRepository.save(new WatchlistAlert(
                                watched.getUser(),
                                AlertType.EONET_STATUS_CHANGE,
                                severity,
                                watched.getEonetEventId(),
                                "Event status changed: " + displayTitle,
                                message,
                                currentStatus,
                                previousStatus,
                                dedupeKey
                        ));
                        createdCount.incrementAndGet();
                    }

                    watched.setLastSeenStatus(currentStatus);
                    watchedEonetEventRepository.save(watched);
                });
            } catch (RuntimeException ex) {
                log.warn(
                        "Failed to evaluate EONET watchlist item {} (event={}): {}",
                        watched.getId(),
                        watched.getEonetEventId(),
                        ex.getMessage()
                );
            }
        }

        return createdCount.get();
    }

    private static Map<String, List<NeoObservation>> indexNeoWsObservations(Map<String, Object> payload) {
        Map<String, Object> nearEarthObjects = NasaPayloadMapper.asMap(payload.get("near_earth_objects"));
        Map<String, List<NeoObservation>> indexed = new HashMap<>();

        for (Map.Entry<String, Object> entry : nearEarthObjects.entrySet()) {
            LocalDate dateKey = NasaPayloadMapper.asLocalDate(entry.getKey());
            for (Map<String, Object> neo : NasaPayloadMapper.asMapList(entry.getValue())) {
                String neoRefId = NasaPayloadMapper.asNonBlankString(
                        neo.get("neo_reference_id"),
                        NasaPayloadMapper.asString(neo.get("id"))
                );
                if (neoRefId == null || neoRefId.isBlank()) {
                    continue;
                }
                String name = NasaPayloadMapper.asString(neo.get("name"));
                boolean hazardous = NasaPayloadMapper.asBoolean(neo.get("is_potentially_hazardous_asteroid"));
                List<Map<String, Object>> approaches = NasaPayloadMapper.asMapList(neo.get("close_approach_data"));

                if (approaches.isEmpty()) {
                    indexed.computeIfAbsent(neoRefId, ignored -> new ArrayList<>())
                            .add(new NeoObservation(neoRefId, name, dateKey, null, hazardous));
                    continue;
                }

                for (Map<String, Object> approach : approaches) {
                    String orbitingBody = NasaPayloadMapper.asString(approach.get("orbiting_body"));
                    if (orbitingBody != null && !orbitingBody.isBlank() && !"Earth".equalsIgnoreCase(orbitingBody)) {
                        continue;
                    }
                    LocalDate approachDate = NasaPayloadMapper.asLocalDate(approach.get("close_approach_date"));
                    if (approachDate == null) {
                        approachDate = dateKey;
                    }
                    Map<String, Object> missDistance = NasaPayloadMapper.asMap(approach.get("miss_distance"));
                    BigDecimal lunarDistance = parseBigDecimal(missDistance.get("lunar"));
                    indexed.computeIfAbsent(neoRefId, ignored -> new ArrayList<>())
                            .add(new NeoObservation(neoRefId, name, approachDate, lunarDistance, hazardous));
                }
            }
        }

        return indexed;
    }

    private static Map<String, EonetObservation> indexEonetObservations(Map<String, Object> payload) {
        Map<String, EonetObservation> indexed = new HashMap<>();

        for (Map<String, Object> feature : NasaPayloadMapper.asMapList(payload.get("features"))) {
            Map<String, Object> props = NasaPayloadMapper.asMap(feature.get("properties"));
            String eventId = NasaPayloadMapper.asString(props.get("id"));
            if (eventId == null || eventId.isBlank()) {
                continue;
            }
            String title = NasaPayloadMapper.asString(props.get("title"));
            String closed = NasaPayloadMapper.asString(props.get("closed"));
            String status = NasaPayloadMapper.asNonBlankString(
                    props.get("status"),
                    (closed == null || closed.isBlank()) ? "open" : "closed"
            ).toLowerCase(Locale.ROOT);
            String observedAt = resolveLatestEonetDate(props);

            EonetObservation existing = indexed.get(eventId);
            if (existing == null || isNewerObservation(observedAt, existing.observedAt())) {
                indexed.put(eventId, new EonetObservation(eventId, title, status, observedAt));
            }
        }

        return indexed;
    }

    private static String resolveLatestEonetDate(Map<String, Object> props) {
        String scalarDate = NasaPayloadMapper.asString(props.get("date"));
        if (scalarDate != null && !scalarDate.isBlank()) {
            return scalarDate.trim();
        }
        Object geometryDates = props.get("geometryDates");
        if (geometryDates instanceof List<?> list && !list.isEmpty()) {
            for (int i = list.size() - 1; i >= 0; i--) {
                String candidate = NasaPayloadMapper.asString(list.get(i));
                if (candidate != null && !candidate.isBlank()) {
                    return candidate.trim();
                }
            }
        }
        return "";
    }

    private static boolean isNewerObservation(String candidate, String existing) {
        if (existing == null || existing.isBlank()) {
            return true;
        }
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        return candidate.compareTo(existing) >= 0;
    }

    private static BigDecimal parseBigDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number num) {
            return BigDecimal.valueOf(num.doubleValue());
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String formatLunarDistance(BigDecimal value) {
        return String.format(Locale.ROOT, "%.2f LD", value);
    }

    private record NeoObservation(
            String neoReferenceId,
            String name,
            LocalDate closeApproachDate,
            BigDecimal lunarDistance,
            boolean hazardous
    ) {
    }

    private record EonetObservation(
            String eventId,
            String title,
            String status,
            String observedAt
    ) {
    }
}
