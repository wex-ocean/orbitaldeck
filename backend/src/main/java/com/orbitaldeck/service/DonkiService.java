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
import com.orbitaldeck.exception.UpstreamServiceException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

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

@Service
public class DonkiService {

    private static final String SOURCE_API = "DONKI";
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
            return new TelemetryEnvelope<>(normalizeEvents(cached), SOURCE_API, Instant.now(), false);
        }

        String startStr = effectiveStart.toString();
        String endStr = effectiveEnd.toString();

        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaFanOutCall(
                "donki",
                () -> {
                    Map<String, Object> aggregated = fetchConcurrently(startStr, endStr);
                    snapshotService.saveSnapshot(SOURCE_API, effectiveEnd, aggregated);
                    return aggregated;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(CacheNames.DONKI, cacheKey, result.value());
        }

        return new TelemetryEnvelope<>(
                normalizeEvents(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private Map<String, Object> fetchConcurrently(String startDate, String endDate) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<Map<String, Object>>> flrFuture = executor.submit(() ->
                    fetchStreamSafely(() -> nasaDonkiClient.getSolarFlares(startDate, endDate))
            );
            Future<List<Map<String, Object>>> cmeFuture = executor.submit(() ->
                    fetchStreamSafely(() -> nasaDonkiClient.getCoronalMassEjections(startDate, endDate))
            );
            Future<List<Map<String, Object>>> gstFuture = executor.submit(() ->
                    fetchStreamSafely(() -> nasaDonkiClient.getGeomagneticStorms(startDate, endDate))
            );

            Map<String, Object> aggregated = new LinkedHashMap<>();
            aggregated.put("flr", awaitResult(flrFuture));
            aggregated.put("cme", awaitResult(cmeFuture));
            aggregated.put("gst", awaitResult(gstFuture));
            return aggregated;
        }
    }

    private List<Map<String, Object>> fetchStreamSafely(
            java.util.function.Supplier<List<Map<String, Object>>> streamCall
    ) {
        try {
            List<Map<String, Object>> result = resilienceExecutor.runNasaRateLimitedWithRetry(streamCall);
            return result != null ? result : List.of();
        } catch (HttpClientErrorException.NotFound ex) {
            return List.of();
        }
    }

    private static List<Map<String, Object>> awaitResult(Future<List<Map<String, Object>>> future) {
        try {
            List<Map<String, Object>> result = future.get();
            return result != null ? result : List.of();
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
                    NasaPayloadMapper.asString(flr.get("sourceLocation")),
                    NasaPayloadMapper.asNullableInt(flr.get("activeRegionNum")),
                    extractLinkedActivityIds(flr.get("linkedEvents"))
            ));
        }

        for (Map<String, Object> cme : NasaPayloadMapper.asMapList(payload.get("cme"))) {
            events.add(new SpaceWeatherEventDto(
                    NasaPayloadMapper.asString(cme.get("activityID")),
                    "CME",
                    NasaPayloadMapper.asString(cme.get("startTime")),
                    null,
                    null,
                    NasaPayloadMapper.asString(cme.get("sourceLocation")),
                    NasaPayloadMapper.asNullableInt(cme.get("activeRegionNum")),
                    extractLinkedActivityIds(cme.get("linkedEvents"))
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
}
