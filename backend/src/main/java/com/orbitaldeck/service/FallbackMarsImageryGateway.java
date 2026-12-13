package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.NasaEpicClient;
import com.orbitaldeck.dto.EpicImageDto;
import com.orbitaldeck.dto.MarsGalleryDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "app.mars.provider", havingValue = "fallback", matchIfMissing = true)
public class FallbackMarsImageryGateway implements MarsImageryGateway {

    private static final String SOURCE_API = "EPIC";
    private static final String PROVIDER_STATUS = "ARCHIVED_FALLBACK";
    private static final String DEPRECATION_NOTICE =
            "NASA Mars Rover Photos API is archived/deprecated. Serving active NASA EPIC Earth natural imagery as fallback.";
    private static final String CACHE_KEY = "natural-latest";
    private static final String ITEMS_KEY = "items";

    private final NasaEpicClient nasaEpicClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public FallbackMarsImageryGateway(
            NasaEpicClient nasaEpicClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.nasaEpicClient = nasaEpicClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @Override
    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<MarsGalleryDto> getMarsPhotos(
            String rover,
            Integer sol,
            String earthDate,
            String camera
    ) {
        Map<String, Object> cached = cacheHelper.get(CacheNames.EPIC, CACHE_KEY, Map.class).orElse(null);
        if (cached != null) {
            return new TelemetryEnvelope<>(toGallery(cached), SOURCE_API, Instant.now(), false);
        }

        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaCall(
                "epic",
                () -> {
                    List<Map<String, Object>> items = nasaEpicClient.getLatestNaturalImages();
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put(ITEMS_KEY, new ArrayList<>(items != null ? items : List.of()));
                    snapshotService.saveSnapshot(SOURCE_API, todayUtc, payload);
                    return payload;
                },
                () -> snapshotService.findLatestSnapshot(SOURCE_API)
                        .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
        );

        if (!result.stale()) {
            cacheHelper.put(CacheNames.EPIC, CACHE_KEY, result.value());
        }

        return new TelemetryEnvelope<>(
                toGallery(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private static MarsGalleryDto toGallery(Map<String, Object> payload) {
        List<EpicImageDto> images = NasaPayloadMapper.asMapList(payload.get(ITEMS_KEY)).stream()
                .map(FallbackMarsImageryGateway::toEpicImageDto)
                .toList();
        return new MarsGalleryDto(PROVIDER_STATUS, DEPRECATION_NOTICE, images);
    }

    private static EpicImageDto toEpicImageDto(Map<String, Object> raw) {
        String identifier = NasaPayloadMapper.asString(raw.get("identifier"));
        String caption = NasaPayloadMapper.asString(raw.get("caption"));
        String image = NasaPayloadMapper.asString(raw.get("image"));
        String date = NasaPayloadMapper.asString(raw.get("date"));
        String imageUrl = buildArchiveUrl(date, image);
        return new EpicImageDto(identifier, caption, image, date, imageUrl);
    }

    private static String buildArchiveUrl(String dateStr, String image) {
        LocalDate date = NasaPayloadMapper.asLocalDate(dateStr);
        if (date == null || image == null || image.isBlank()) {
            return null;
        }
        return String.format(
                "https://epic.gsfc.nasa.gov/archive/natural/%04d/%02d/%02d/png/%s.png",
                date.getYear(),
                date.getMonthValue(),
                date.getDayOfMonth(),
                image.trim()
        );
    }
}
