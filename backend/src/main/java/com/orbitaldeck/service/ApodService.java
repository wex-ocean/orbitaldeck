package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.NasaApodClient;
import com.orbitaldeck.dto.ApodDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ApodService {

    private static final String SOURCE_API = "APOD";
    private static final String DEFAULT_COPYRIGHT = "Public Domain (NASA)";
    private static final String ITEMS_KEY = "items";

    private final NasaApodClient nasaApodClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public ApodService(
            NasaApodClient nasaApodClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.nasaApodClient = nasaApodClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<List<ApodDto>> getApod(LocalDate date, Integer count) {
        if (date != null && count != null) {
            throw new BadRequestException("Parameters 'date' and 'count' cannot be combined.");
        }
        if (count != null && (count < 1 || count > 20)) {
            throw new BadRequestException("Parameter 'count' must be between 1 and 20.");
        }

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        String cacheName = (date != null && date.isBefore(todayUtc))
                ? CacheNames.APOD_HISTORICAL
                : CacheNames.APOD_TODAY;
        String cacheKey = count != null
                ? "count:" + count
                : "date:" + (date != null ? date : todayUtc);

        Map<String, Object> cached = cacheHelper.get(cacheName, cacheKey, Map.class).orElse(null);
        if (cached != null) {
            return new TelemetryEnvelope<>(mapItems(cached), SOURCE_API, Instant.now(), false);
        }

        LocalDate snapshotDate = date != null ? date : todayUtc;
        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaCall(
                "apod",
                () -> {
                    List<Map<String, Object>> rawItems = count != null
                            ? nasaApodClient.getApodByCount(count)
                            : List.of(nasaApodClient.getApodByDate(date != null ? date.toString() : null));
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put(ITEMS_KEY, new ArrayList<>(rawItems != null ? rawItems : List.of()));
                    snapshotService.saveSnapshot(SOURCE_API, snapshotDate, payload);
                    return payload;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(cacheName, cacheKey, result.value());
        }

        return new TelemetryEnvelope<>(
                mapItems(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private List<ApodDto> mapItems(Map<String, Object> payload) {
        return NasaPayloadMapper.asMapList(payload.get(ITEMS_KEY)).stream()
                .map(ApodService::toApodDto)
                .toList();
    }

    private static ApodDto toApodDto(Map<String, Object> raw) {
        return new ApodDto(
                NasaPayloadMapper.asLocalDate(raw.get("date")),
                NasaPayloadMapper.asString(raw.get("title")),
                NasaPayloadMapper.asString(raw.get("explanation")),
                NasaPayloadMapper.asString(raw.get("media_type")),
                NasaPayloadMapper.asString(raw.get("url")),
                NasaPayloadMapper.asString(raw.get("hdurl")),
                NasaPayloadMapper.asNonBlankString(raw.get("copyright"), DEFAULT_COPYRIGHT),
                NasaPayloadMapper.asNonBlankString(raw.get("service_version"), "v1")
        );
    }
}
