package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.NasaDonkiClient;
import com.orbitaldeck.dto.SpaceWeatherEventDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import com.orbitaldeck.exception.UpstreamRateLimitException;
import com.orbitaldeck.exception.UpstreamServiceException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

@Service
public class DonkiService {

    private static final Logger log = LoggerFactory.getLogger(DonkiService.class);
    private static final String SOURCE_API = "DONKI";
    private static final String WARNINGS_KEY = "warnings";
    private static final int MAX_RANGE_DAYS = 30;

    private final NasaDonkiClient nasaDonkiClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public DonkiService(
            NasaDonkiClient nasaDonkiClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.nasaDonkiClient = nasaDonkiClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<List<SpaceWeatherEventDto>> getSpaceWeather(LocalDate startDate, LocalDate endDate) {
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate effectiveEnd = endDate != null ? endDate : todayUtc;
        LocalDate effectiveStart = startDate != null ? startDate : effectiveEnd.minusDays(7);

        if (effectiveEnd.isBefore(effectiveStart)) {
            throw new BadRequestException("'endDate' must not be earlier than 'startDate'.");
        }
        if (ChronoUnit.DAYS.between(effectiveStart, effectiveEnd) > MAX_RANGE_DAYS) {
            throw new BadRequestException("DONKI space-weather query range cannot exceed 30 days.");
        }

        String cacheKey = effectiveStart + ":" + effectiveEnd;
        Map<String, Object> cached = cacheHelper.get(CacheNames.DONKI, cacheKey, Map.class).orElse(null);
        if (cached != null) {
            List<String> cachedWarnings = extractWarnings(cached);
            return new TelemetryEnvelope<>(
                    normalizeEvents(cached),
                    SOURCE_API,
                    Instant.now(),
                    !cachedWarnings.isEmpty(),
                    cachedWarnings
            );
        }

        String startStr = effectiveStart.toString();
        String endStr = effectiveEnd.toString();

        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaFanOutCall(
                "donki",
                () -> {
                    Map<String, Object> aggregated = fetchConcurrently(startStr, endStr);
                    if (extractWarnings(aggregated).isEmpty()
                            || snapshotService.findLatestSnapshot(SOURCE_API).isEmpty()) {
                        snapshotService.saveSnapshot(SOURCE_API, effectiveEnd, aggregated);
                    }
                    return aggregated;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(CacheNames.DONKI, cacheKey, result.value());
        }

        List<String> warnings = extractWarnings(result.value());
        return new TelemetryEnvelope<>(
                normalizeEvents(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale() || !warnings.isEmpty(),
                warnings
        );
    }

    private Map<String, Object> fetchConcurrently(String startDate, String endDate) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<StreamFetchResult> flrFuture = executor.submit(() ->
                    fetchStream("FLR", () -> nasaDonkiClient.getSolarFlares(startDate, endDate))
            );
            Future<StreamFetchResult> cmeFuture = executor.submit(() ->
                    fetchStream("CME", () -> nasaDonkiClient.getCoronalMassEjections(startDate, endDate))
            );
            Future<StreamFetchResult> gstFuture = executor.submit(() ->
                    fetchStream("GST", () -> nasaDonkiClient.getGeomagneticStorms(startDate, endDate))
            );

            StreamFetchResult flr = awaitResult(flrFuture);
            StreamFetchResult cme = awaitResult(cmeFuture);
            StreamFetchResult gst = awaitResult(gstFuture);

            if (flr.failure() != null && cme.failure() != null && gst.failure() != null) {
                throw selectPrimaryFailure(flr.failure(), cme.failure(), gst.failure());
            }

            List<String> warnings = new ArrayList<>();
            if (flr.warning() != null) {
                warnings.add(flr.warning());
            }
            if (cme.warning() != null) {
                warnings.add(cme.warning());
            }
            if (gst.warning() != null) {
                warnings.add(gst.warning());
            }

            Map<String, Object> aggregated = new LinkedHashMap<>();
            aggregated.put("flr", flr.items());
            aggregated.put("cme", cme.items());
            aggregated.put("gst", gst.items());
            if (!warnings.isEmpty()) {
                aggregated.put(WARNINGS_KEY, List.copyOf(warnings));
            }
            return aggregated;
        }
    }

    private StreamFetchResult fetchStream(
            String streamName,
            Supplier<List<Map<String, Object>>> streamCall
    ) {
        try {
            List<Map<String, Object>> result = resilienceExecutor.runNasaRateLimitedWithRetry(streamCall);
            return new StreamFetchResult(streamName, result != null ? result : List.of(), null, null);
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("DONKI {} stream returned 404 Not Found: {}", streamName, ex.getMessage());
            return new StreamFetchResult(
                    streamName,
                    List.of(),
                    streamName + " stream unavailable (HTTP 404 from NASA DONKI).",
                    ex
            );
        } catch (UpstreamRateLimitException ex) {
            log.warn("DONKI {} stream rate-limited (retry after {}s)", streamName, ex.getRetryAfterSeconds());
            return new StreamFetchResult(
                    streamName,
                    List.of(),
                    streamName + " stream rate-limited by NASA API.",
                    ex
            );
        } catch (UpstreamServiceException | RestClientException | RequestNotPermitted ex) {
            log.warn("DONKI {} stream temporarily unavailable: {}", streamName, ex.getMessage());
            return new StreamFetchResult(
                    streamName,
                    List.of(),
                    streamName + " stream temporarily unavailable.",
                    ex
            );
        }
    }

    private static RuntimeException selectPrimaryFailure(RuntimeException... failures) {
        for (RuntimeException failure : failures) {
            if (failure instanceof UpstreamRateLimitException) {
                return failure;
            }
        }
        for (RuntimeException failure : failures) {
            if (failure instanceof UpstreamServiceException) {
                return failure;
            }
        }
        return failures[0];
    }

    private static StreamFetchResult awaitResult(Future<StreamFetchResult> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new UpstreamServiceException("Interrupted while fetching DONKI telemetry.", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new UpstreamServiceException("Failed to fetch DONKI telemetry.", cause);
        }
    }

    private static List<String> extractWarnings(Map<String, Object> payload) {
        Object raw = payload.get(WARNINGS_KEY);
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        return list.stream()
                .map(NasaPayloadMapper::asString)
                .filter(str -> str != null && !str.isBlank())
                .toList();
    }

    private static List<SpaceWeatherEventDto> normalizeEvents(Map<String, Object> payload) {
        List<SpaceWeatherEventDto> events = new ArrayList<>();

        for (Map<String, Object> flr : NasaPayloadMapper.asMapList(payload.get("flr"))) {
            String peakTime = NasaPayloadMapper.asNonBlankString(
                    flr.get("peakTime"),
                    NasaPayloadMapper.asString(flr.get("beginTime"))
            );
            events.add(new SpaceWeatherEventDto(
                    NasaPayloadMapper.asString(flr.get("flrID")),
                    "FLR",
                    peakTime,
                    NasaPayloadMapper.asString(flr.get("endTime")),
                    NasaPayloadMapper.asString(flr.get("classType")),
                    NasaPayloadMapper.asNonBlankString(flr.get("sourceLocation"), null),
                    NasaPayloadMapper.asNullableInt(flr.get("activeRegionNum")),
                    extractLinkedActivityIds(flr.get("linkedEvents"))
            ));
        }

        for (Map<String, Object> cme : NasaPayloadMapper.asMapList(payload.get("cme"))) {
            Map<String, Object> primaryAnalysis = extractPrimaryCmeAnalysis(cme.get("cmeAnalyses"));
            Double cmeSpeedKms = NasaPayloadMapper.asNullableDouble(primaryAnalysis.get("speed"));
            Double cmeHalfAngleDeg = NasaPayloadMapper.asNullableDouble(primaryAnalysis.get("halfAngle"));
            String cmeType = NasaPayloadMapper.asNonBlankString(primaryAnalysis.get("type"), null);

            events.add(new SpaceWeatherEventDto(
                    NasaPayloadMapper.asString(cme.get("activityID")),
                    "CME",
                    NasaPayloadMapper.asString(cme.get("startTime")),
                    null,
                    null,
                    NasaPayloadMapper.asNonBlankString(cme.get("sourceLocation"), null),
                    NasaPayloadMapper.asNullableInt(cme.get("activeRegionNum")),
                    extractLinkedActivityIds(cme.get("linkedEvents")),
                    cmeSpeedKms,
                    cmeHalfAngleDeg,
                    cmeType
            ));
        }

        for (Map<String, Object> gst : NasaPayloadMapper.asMapList(payload.get("gst"))) {
            String maxKpClass = extractMaxKpClass(gst.get("allKpIndex"));
            events.add(new SpaceWeatherEventDto(
                    NasaPayloadMapper.asString(gst.get("gstID")),
                    "GST",
                    NasaPayloadMapper.asString(gst.get("startTime")),
                    null,
                    maxKpClass,
                    null,
                    null,
                    extractLinkedActivityIds(gst.get("linkedEvents"))
            ));
        }

        events.sort(Comparator.comparing(
                SpaceWeatherEventDto::peakTime,
                Comparator.nullsLast(Comparator.reverseOrder())
        ));
        return List.copyOf(events);
    }

    private static Map<String, Object> extractPrimaryCmeAnalysis(Object rawAnalyses) {
        List<Map<String, Object>> analyses = NasaPayloadMapper.asMapList(rawAnalyses);
        if (analyses.isEmpty()) {
            return Map.of();
        }
        return analyses.stream()
                .filter(entry -> NasaPayloadMapper.asBoolean(entry.get("isMostAccurate")))
                .findFirst()
                .orElse(analyses.getFirst());
    }

    private static List<String> extractLinkedActivityIds(Object rawLinkedEvents) {
        return NasaPayloadMapper.asMapList(rawLinkedEvents).stream()
                .map(item -> NasaPayloadMapper.asString(item.get("activityID")))
                .filter(id -> id != null && !id.isBlank())
                .toList();
    }

    private static String extractMaxKpClass(Object rawAllKpIndex) {
        return NasaPayloadMapper.asMapList(rawAllKpIndex).stream()
                .map(kp -> NasaPayloadMapper.asNullableDouble(kp.get("kpIndex")))
                .filter(val -> val != null)
                .max(Double::compareTo)
                .map(kp -> "Kp " + kp)
                .orElse(null);
    }

    private record StreamFetchResult(
            String streamName,
            List<Map<String, Object>> items,
            String warning,
            RuntimeException failure
    ) {
    }
}
