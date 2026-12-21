package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.EonetClient;
import com.orbitaldeck.dto.EonetCategoryDto;
import com.orbitaldeck.dto.EonetEventPropertiesDto;
import com.orbitaldeck.dto.EonetFeatureCollectionDto;
import com.orbitaldeck.dto.EonetFeatureDto;
import com.orbitaldeck.dto.EonetGeometryDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class EonetService {

    private static final String SOURCE_API = "EONET";

    private final EonetClient eonetClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public EonetService(
            EonetClient eonetClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.eonetClient = eonetClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<EonetFeatureCollectionDto> getEarthEvents(
            String category,
            String status,
            Integer days,
            String bbox
    ) {
        if (days != null && (days < 1 || days > 365)) {
            throw new BadRequestException("'days' must be between 1 and 365.");
        }

        String normalizedCategory = blankToNull(category);
        String normalizedStatus = normalizeStatus(status);
        String normalizedBbox = blankToNull(bbox);
        Integer effectiveDays = days != null ? days : 30;

        String cacheKey = String.format(
                "cat=%s|status=%s|days=%s|bbox=%s",
                normalizedCategory,
                normalizedStatus,
                effectiveDays,
                normalizedBbox
        );

        Map<String, Object> cached = cacheHelper.get(CacheNames.EONET, cacheKey, Map.class).orElse(null);
        if (cached != null) {
            return new TelemetryEnvelope<>(toFeatureCollection(cached), SOURCE_API, Instant.now(), false);
        }

        boolean isUnfilteredSnapshot = normalizedCategory == null
                && normalizedStatus == null
                && normalizedBbox == null;
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeEonetCall(
                () -> {
                    Map<String, Object> payload = eonetClient.getEventsGeoJson(
                            normalizedCategory,
                            normalizedStatus,
                            effectiveDays,
                            normalizedBbox
                    );
                    if (isUnfilteredSnapshot || snapshotService.findLatestSnapshot(SOURCE_API).isEmpty()) {
                        snapshotService.saveSnapshot(SOURCE_API, todayUtc, payload);
                    }
                    return payload;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(CacheNames.EONET, cacheKey, result.value());
        }

        return new TelemetryEnvelope<>(
                toFeatureCollection(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private static EonetFeatureCollectionDto toFeatureCollection(Map<String, Object> raw) {
        String type = NasaPayloadMapper.asNonBlankString(raw.get("type"), "FeatureCollection");
        List<EonetFeatureDto> features = NasaPayloadMapper.asMapList(raw.get("features")).stream()
                .map(EonetService::toFeatureDto)
                .toList();
        return new EonetFeatureCollectionDto(type, features);
    }

    private static EonetFeatureDto toFeatureDto(Map<String, Object> rawFeature) {
        String featureType = NasaPayloadMapper.asNonBlankString(rawFeature.get("type"), "Feature");

        Map<String, Object> rawGeometry = NasaPayloadMapper.asMap(rawFeature.get("geometry"));
        EonetGeometryDto geometry = rawGeometry.isEmpty()
                ? null
                : new EonetGeometryDto(
                        NasaPayloadMapper.asString(rawGeometry.get("type")),
                        rawGeometry.get("coordinates")
                );

        Map<String, Object> props = NasaPayloadMapper.asMap(rawFeature.get("properties"));
        String closed = NasaPayloadMapper.asString(props.get("closed"));
        String status = NasaPayloadMapper.asNonBlankString(
                props.get("status"),
                closed == null ? "open" : "closed"
        );

        List<EonetCategoryDto> categories = NasaPayloadMapper.asMapList(props.get("categories")).stream()
                .map(cat -> new EonetCategoryDto(
                        NasaPayloadMapper.asString(cat.get("id")),
                        NasaPayloadMapper.asString(cat.get("title"))
                ))
                .toList();

        EonetEventPropertiesDto properties = new EonetEventPropertiesDto(
                NasaPayloadMapper.asString(props.get("id")),
                NasaPayloadMapper.asString(props.get("title")),
                NasaPayloadMapper.asString(props.get("description")),
                NasaPayloadMapper.asString(props.get("link")),
                closed,
                status,
                NasaPayloadMapper.asString(props.get("date")),
                NasaPayloadMapper.asNullableDouble(props.get("magnitudeValue")),
                NasaPayloadMapper.asString(props.get("magnitudeUnit")),
                categories
        );

        return new EonetFeatureDto(featureType, geometry, properties);
    }

    private static String normalizeStatus(String value) {
        String normalized = blankToNull(value);
        if (normalized == null || "all".equalsIgnoreCase(normalized)) {
            return null;
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
