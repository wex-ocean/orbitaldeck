package com.orbitaldeck.service;

import com.orbitaldeck.domain.AppUser;
import com.orbitaldeck.domain.WatchedEonetEvent;
import com.orbitaldeck.domain.WatchlistAsteroid;
import com.orbitaldeck.dto.CreateWatchedEventRequest;
import com.orbitaldeck.dto.CreateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.WatchedEventDto;
import com.orbitaldeck.dto.WatchlistAsteroidDto;
import com.orbitaldeck.exception.DuplicateWatchlistItemException;
import com.orbitaldeck.exception.ResourceNotFoundException;
import com.orbitaldeck.repository.AppUserRepository;
import com.orbitaldeck.repository.WatchedEonetEventRepository;
import com.orbitaldeck.repository.WatchlistAsteroidRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WatchlistService {

    private final AppUserRepository appUserRepository;
    private final WatchlistAsteroidRepository watchlistAsteroidRepository;
    private final WatchedEonetEventRepository watchedEonetEventRepository;

    public WatchlistService(
            AppUserRepository appUserRepository,
            WatchlistAsteroidRepository watchlistAsteroidRepository,
            WatchedEonetEventRepository watchedEonetEventRepository
    ) {
        this.appUserRepository = appUserRepository;
        this.watchlistAsteroidRepository = watchlistAsteroidRepository;
        this.watchedEonetEventRepository = watchedEonetEventRepository;
    }

    @Transactional(readOnly = true)
    public List<WatchlistAsteroidDto> listAsteroids(UUID userId) {
        return watchlistAsteroidRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(WatchlistService::toAsteroidDto)
                .toList();
    }

    @Transactional
    public WatchlistAsteroidDto addAsteroid(UUID userId, CreateWatchlistAsteroidRequest request) {
        String neoRefId = request.neoReferenceId().trim();
        if (watchlistAsteroidRepository.existsByUserIdAndNeoReferenceId(userId, neoRefId)) {
            throw new DuplicateWatchlistItemException(
                    "Asteroid '" + neoRefId + "' is already in your watchlist."
            );
        }

        AppUser user = requireUser(userId);
        boolean notifyOnHazardous = request.notifyOnHazardous() == null || request.notifyOnHazardous();

        WatchlistAsteroid entity = new WatchlistAsteroid(
                user,
                neoRefId,
                request.asteroidName().trim(),
                request.alertThresholdLunarDist(),
                notifyOnHazardous
        );
        return toAsteroidDto(watchlistAsteroidRepository.save(entity));
    }

    @Transactional
    public void deleteAsteroid(UUID userId, UUID id) {
        WatchlistAsteroid entity = watchlistAsteroidRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Watchlist asteroid not found."));
        watchlistAsteroidRepository.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<WatchedEventDto> listEvents(UUID userId) {
        return watchedEonetEventRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(WatchlistService::toEventDto)
                .toList();
    }

    @Transactional
    public WatchedEventDto addEvent(UUID userId, CreateWatchedEventRequest request) {
        String eventId = request.eonetEventId().trim();
        if (watchedEonetEventRepository.existsByUserIdAndEonetEventId(userId, eventId)) {
            throw new DuplicateWatchlistItemException(
                    "EONET event '" + eventId + "' is already in your watchlist."
            );
        }

        AppUser user = requireUser(userId);
        WatchedEonetEvent entity = new WatchedEonetEvent(
                user,
                eventId,
                request.title().trim(),
                request.categoryId().trim(),
                request.lastSeenStatus().trim()
        );
        return toEventDto(watchedEonetEventRepository.save(entity));
    }

    @Transactional
    public void deleteEvent(UUID userId, UUID id) {
        WatchedEonetEvent entity = watchedEonetEventRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Watched event not found."));
        watchedEonetEventRepository.delete(entity);
    }

    private AppUser requireUser(UUID userId) {
        return appUserRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
    }

    private static WatchlistAsteroidDto toAsteroidDto(WatchlistAsteroid entity) {
        return new WatchlistAsteroidDto(
                entity.getId(),
                entity.getNeoReferenceId(),
                entity.getAsteroidName(),
                entity.getAlertThresholdLunarDist(),
                entity.isNotifyOnHazardous(),
                entity.getCreatedAt()
        );
    }

    private static WatchedEventDto toEventDto(WatchedEonetEvent entity) {
        return new WatchedEventDto(
                entity.getId(),
                entity.getEonetEventId(),
                entity.getTitle(),
                entity.getCategoryId(),
                entity.getLastSeenStatus(),
                entity.getCreatedAt()
        );
    }
}
