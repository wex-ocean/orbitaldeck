package com.orbitaldeck.service;

import com.orbitaldeck.cache.CacheNames;
import com.orbitaldeck.cache.TelemetryCacheHelper;
import com.orbitaldeck.cache.TelemetryResilienceExecutor;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.ResilientResult;
import com.orbitaldeck.cache.TelemetryResilienceExecutor.SnapshotFallback;
import com.orbitaldeck.client.NasaNeoClient;
import com.orbitaldeck.dto.AsteroidDetailDto;
import com.orbitaldeck.dto.AsteroidSummaryDto;
import com.orbitaldeck.dto.CloseApproachDto;
import com.orbitaldeck.dto.OrbitalDataDto;
import com.orbitaldeck.dto.PagedResponse;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class NeoWsService {

    private static final String SOURCE_API = "NEOWS";
    private static final int MAX_FEED_DAYS = 7;

    private final NasaNeoClient nasaNeoClient;
    private final TelemetryCacheHelper cacheHelper;
    private final TelemetryResilienceExecutor resilienceExecutor;
    private final SnapshotService snapshotService;

    public NeoWsService(
            NasaNeoClient nasaNeoClient,
            TelemetryCacheHelper cacheHelper,
            TelemetryResilienceExecutor resilienceExecutor,
            SnapshotService snapshotService
    ) {
        this.nasaNeoClient = nasaNeoClient;
        this.cacheHelper = cacheHelper;
        this.resilienceExecutor = resilienceExecutor;
        this.snapshotService = snapshotService;
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>> getFeed(
            LocalDate startDate,
            LocalDate endDate,
            boolean hazardousOnly,
            String sortBy,
            String sortDir,
            int page,
            int size
    ) {
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        LocalDate effectiveStart = startDate != null ? startDate : todayUtc;
        LocalDate effectiveEnd = endDate != null ? endDate : effectiveStart.plusDays(6);

        if (effectiveEnd.isBefore(effectiveStart)) {
            throw new BadRequestException("'endDate' must not be earlier than 'startDate'.");
        }
        long daySpan = ChronoUnit.DAYS.between(effectiveStart, effectiveEnd);
        if (daySpan > MAX_FEED_DAYS) {
            throw new BadRequestException("NeoWs feed date range cannot exceed 7 days.");
        }
        if (page < 0) {
            throw new BadRequestException("'page' must be 0 or greater.");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("'size' must be between 1 and 100.");
        }

        String normalizedSortBy = normalizeSortBy(sortBy);
        boolean descending = normalizeDescending(sortDir);

        String cacheName = effectiveEnd.isBefore(todayUtc)
                ? CacheNames.NEOWS_FEED_PAST
                : CacheNames.NEOWS_FEED_ACTIVE;
        String cacheKey = effectiveStart + ":" + effectiveEnd;

        Map<String, Object> cached = cacheHelper.get(cacheName, cacheKey, Map.class).orElse(null);
        Instant fetchedAt;
        boolean stale;
        Map<String, Object> rawFeed;

        if (cached != null) {
            rawFeed = cached;
            fetchedAt = Instant.now();
            stale = false;
        } else {
            ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaCall(
                    "neows",
                    () -> {
                        Map<String, Object> payload = nasaNeoClient.getFeed(
                                effectiveStart.toString(),
                                effectiveEnd.toString()
                        );
                        snapshotService.saveSnapshot(SOURCE_API, effectiveStart, payload);
                        return payload;
                    },
                    () -> snapshotService.findLatestSnapshot(SOURCE_API)
                            .map(s -> new SnapshotFallback<>(s.getPayload(), s.getUpdatedAt()))
            );
            rawFeed = result.value();
            fetchedAt = result.fetchedAt();
            stale = result.stale();
            if (!stale) {
                cacheHelper.put(cacheName, cacheKey, rawFeed);
            }
        }

        List<AsteroidSummaryDto> flattened = flattenFeed(rawFeed).stream()
                .filter(item -> !hazardousOnly || item.hazardous())
                .sorted(buildComparator(normalizedSortBy, descending))
                .toList();

        PagedResponse<AsteroidSummaryDto> paged = paginate(flattened, page, size);
        return new TelemetryEnvelope<>(paged, SOURCE_API, fetchedAt, stale);
    }

    @SuppressWarnings("unchecked")
    public TelemetryEnvelope<AsteroidDetailDto> getAsteroidDetail(String neoId) {
        if (neoId == null || neoId.isBlank()) {
            throw new BadRequestException("Asteroid 'neoId' must not be blank.");
        }
        String trimmedId = neoId.trim();

        Map<String, Object> cached = cacheHelper.get(CacheNames.NEOWS_DETAIL, trimmedId, Map.class).orElse(null);
        if (cached != null) {
            return new TelemetryEnvelope<>(toAsteroidDetail(cached), SOURCE_API, Instant.now(), false);
        }

        ResilientResult<Map<String, Object>> result = resilienceExecutor.executeNasaCall(
                "neows",
                () -> nasaNeoClient.getAsteroidById(trimmedId),
                Optional::empty
        );

        if (!result.stale()) {
            cacheHelper.put(CacheNames.NEOWS_DETAIL, trimmedId, result.value());
        }

        return new TelemetryEnvelope<>(
                toAsteroidDetail(result.value()),
                SOURCE_API,
                result.fetchedAt(),
                result.stale()
        );
    }

    private static List<AsteroidSummaryDto> flattenFeed(Map<String, Object> rawFeed) {
        Map<String, Object> nearEarthObjects = NasaPayloadMapper.asMap(rawFeed.get("near_earth_objects"));
        return nearEarthObjects.entrySet().stream()
                .flatMap(entry -> {
                    LocalDate dateKey = NasaPayloadMapper.asLocalDate(entry.getKey());
                    return NasaPayloadMapper.asMapList(entry.getValue()).stream()
                            .map(neo -> toSummaryDto(neo, dateKey));
                })
                .toList();
    }

    private static AsteroidSummaryDto toSummaryDto(Map<String, Object> neo, LocalDate fallbackDate) {
        Map<String, Object> diameterKm = NasaPayloadMapper.asMap(
                NasaPayloadMapper.asMap(neo.get("estimated_diameter")).get("kilometers")
        );
        double minDiameter = NasaPayloadMapper.asDouble(diameterKm.get("estimated_diameter_min"));
        double maxDiameter = NasaPayloadMapper.asDouble(diameterKm.get("estimated_diameter_max"));
        double avgDiameterKm = (minDiameter + maxDiameter) / 2.0;

        List<Map<String, Object>> approaches = NasaPayloadMapper.asMapList(neo.get("close_approach_data"));
        Map<String, Object> firstApproach = approaches.isEmpty() ? Map.of() : approaches.getFirst();
        Map<String, Object> missDistance = NasaPayloadMapper.asMap(firstApproach.get("miss_distance"));

        LocalDate closeApproachDate = NasaPayloadMapper.asLocalDate(firstApproach.get("close_approach_date"));
        if (closeApproachDate == null) {
            closeApproachDate = fallbackDate;
        }

        return new AsteroidSummaryDto(
                NasaPayloadMapper.asString(neo.get("neo_reference_id")),
                NasaPayloadMapper.asString(neo.get("name")),
                avgDiameterKm,
                NasaPayloadMapper.asDouble(missDistance.get("kilometers")),
                NasaPayloadMapper.asDouble(missDistance.get("lunar")),
                closeApproachDate,
                NasaPayloadMapper.asBoolean(neo.get("is_potentially_hazardous_asteroid"))
        );
    }

    private static AsteroidDetailDto toAsteroidDetail(Map<String, Object> neo) {
        AsteroidSummaryDto summary = toSummaryDto(neo, null);

        Map<String, Object> orbitalMap = NasaPayloadMapper.asMap(neo.get("orbital_data"));
        Map<String, Object> orbitClass = NasaPayloadMapper.asMap(orbitalMap.get("orbit_class"));
        OrbitalDataDto orbitalData = new OrbitalDataDto(
                NasaPayloadMapper.asString(orbitalMap.get("orbit_id")),
                NasaPayloadMapper.asString(orbitalMap.get("orbit_determination_date")),
                NasaPayloadMapper.asString(orbitalMap.get("first_observation_date")),
                NasaPayloadMapper.asString(orbitalMap.get("last_observation_date")),
                NasaPayloadMapper.asString(orbitalMap.get("orbital_period")),
                NasaPayloadMapper.asString(orbitalMap.get("eccentricity")),
                NasaPayloadMapper.asString(orbitalMap.get("inclination")),
                NasaPayloadMapper.asString(orbitalMap.get("semi_major_axis")),
                NasaPayloadMapper.asString(orbitalMap.get("perihelion_distance")),
                NasaPayloadMapper.asString(orbitalMap.get("aphelion_distance")),
                NasaPayloadMapper.asString(orbitClass.get("orbit_class_type")),
                NasaPayloadMapper.asString(orbitClass.get("orbit_class_description"))
        );

        List<CloseApproachDto> closeApproaches = NasaPayloadMapper.asMapList(neo.get("close_approach_data"))
                .stream()
                .map(approach -> {
                    Map<String, Object> velocity = NasaPayloadMapper.asMap(approach.get("relative_velocity"));
                    Map<String, Object> missDistance = NasaPayloadMapper.asMap(approach.get("miss_distance"));
                    return new CloseApproachDto(
                            NasaPayloadMapper.asLocalDate(approach.get("close_approach_date")),
                            NasaPayloadMapper.asString(approach.get("close_approach_date_full")),
                            NasaPayloadMapper.asDouble(velocity.get("kilometers_per_hour")),
                            NasaPayloadMapper.asDouble(missDistance.get("kilometers")),
                            NasaPayloadMapper.asDouble(missDistance.get("lunar")),
                            NasaPayloadMapper.asString(approach.get("orbiting_body"))
                    );
                })
                .toList();

        return new AsteroidDetailDto(summary, orbitalData, closeApproaches);
    }

    private static String normalizeSortBy(String sortBy) {
        if (sortBy == null || sortBy.isBlank() || "missDistance".equalsIgnoreCase(sortBy)) {
            return "missDistance";
        }
        if ("diameter".equalsIgnoreCase(sortBy)) {
            return "diameter";
        }
        throw new BadRequestException("Unsupported 'sortBy' value '" + sortBy + "'. Allowed: missDistance, diameter.");
    }

    private static boolean normalizeDescending(String sortDir) {
        if (sortDir == null || sortDir.isBlank() || "asc".equalsIgnoreCase(sortDir)) {
            return false;
        }
        if ("desc".equalsIgnoreCase(sortDir)) {
            return true;
        }
        throw new BadRequestException("Unsupported 'sortDir' value '" + sortDir + "'. Allowed: asc, desc.");
    }

    private static Comparator<AsteroidSummaryDto> buildComparator(String sortBy, boolean descending) {
        Comparator<AsteroidSummaryDto> comparator = "diameter".equals(sortBy)
                ? Comparator.comparingDouble(AsteroidSummaryDto::avgDiameterKm)
                : Comparator.comparingDouble(AsteroidSummaryDto::missDistanceKm);
        comparator = comparator.thenComparing(
                AsteroidSummaryDto::neoReferenceId,
                Comparator.nullsLast(String::compareTo)
        );
        return descending ? comparator.reversed() : comparator;
    }

    private static <T> PagedResponse<T> paginate(List<T> items, int page, int size) {
        long totalElements = items.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        int fromIndex = Math.min(page * size, items.size());
        int toIndex = Math.min(fromIndex + size, items.size());
        List<T> content = items.subList(fromIndex, toIndex);
        return new PagedResponse<>(content, page, size, totalElements, totalPages);
    }
}
