package com.orbitaldeck.service;

import com.orbitaldeck.domain.AppUser;
import com.orbitaldeck.domain.WatchedEonetEvent;
import com.orbitaldeck.domain.WatchlistAlert;
import com.orbitaldeck.domain.WatchlistAsteroid;
import com.orbitaldeck.dto.AcknowledgeAllAlertsResponse;
import com.orbitaldeck.dto.CreateWatchedEventRequest;
import com.orbitaldeck.dto.CreateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.UpdateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.WatchedEventDto;
import com.orbitaldeck.dto.WatchlistAlertDto;
import com.orbitaldeck.dto.WatchlistAlertInboxDto;
import com.orbitaldeck.dto.WatchlistAsteroidDto;
import com.orbitaldeck.exception.BadRequestException;
import com.orbitaldeck.exception.DuplicateWatchlistItemException;
import com.orbitaldeck.exception.ResourceNotFoundException;
import com.orbitaldeck.repository.AppUserRepository;
import com.orbitaldeck.repository.WatchedEonetEventRepository;
import com.orbitaldeck.repository.WatchlistAlertRepository;
import com.orbitaldeck.repository.WatchlistAsteroidRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class WatchlistService {

    private final AppUserRepository appUserRepository;
    private final WatchlistAsteroidRepository watchlistAsteroidRepository;
    private final WatchedEonetEventRepository watchedEonetEventRepository;
    private final WatchlistAlertRepository watchlistAlertRepository;

    public WatchlistService(
            AppUserRepository appUserRepository,
            WatchlistAsteroidRepository watchlistAsteroidRepository,
            WatchedEonetEventRepository watchedEonetEventRepository,
            WatchlistAlertRepository watchlistAlertRepository
    ) {
        this.appUserRepository = appUserRepository;
        this.watchlistAsteroidRepository = watchlistAsteroidRepository;
        this.watchedEonetEventRepository = watchedEonetEventRepository;
        this.watchlistAlertRepository = watchlistAlertRepository;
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
    public WatchlistAsteroidDto updateAsteroid(
            UUID userId,
            UUID id,
            UpdateWatchlistAsteroidRequest request
    ) {
        if (request == null
                || (request.alertThresholdLunarDist() == null && request.notifyOnHazardous() == null)) {
            throw new BadRequestException(
                    "At least one field ('alertThresholdLunarDist' or 'notifyOnHazardous') must be provided."
            );
        }
        if (request.alertThresholdLunarDist() != null
                && request.alertThresholdLunarDist().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Alert threshold lunar distance must be positive.");
        }

        WatchlistAsteroid entity = watchlistAsteroidRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Watchlist asteroid not found."));

        if (request.alertThresholdLunarDist() != null) {
            entity.setAlertThresholdLunarDist(request.alertThresholdLunarDist());
        }
        if (request.notifyOnHazardous() != null) {
            entity.setNotifyOnHazardous(request.notifyOnHazardous());
        }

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

    @Transactional(readOnly = true)
    public WatchlistAlertInboxDto listAlerts(UUID userId, boolean unacknowledgedOnly) {
        List<WatchlistAlert> alerts = unacknowledgedOnly
                ? watchlistAlertRepository.findAllByUserIdAndAcknowledgedFalseOrderByCreatedAtDesc(userId)
                : watchlistAlertRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        long unacknowledgedCount = unacknowledgedOnly
                ? alerts.size()
                : watchlistAlertRepository.countByUserIdAndAcknowledgedFalse(userId);
        List<WatchlistAlertDto> dtos = alerts.stream()
                .map(WatchlistService::toAlertDto)
                .toList();
        return new WatchlistAlertInboxDto(dtos, unacknowledgedCount);
    }

    @Transactional
    public WatchlistAlertDto acknowledgeAlert(UUID userId, UUID alertId) {
        WatchlistAlert alert = watchlistAlertRepository.findByIdAndUserId(alertId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Watchlist alert not found."));
        if (!alert.isAcknowledged()) {
            alert.setAcknowledged(true);
            alert = watchlistAlertRepository.save(alert);
        }
        return toAlertDto(alert);
    }

    @Transactional
    public AcknowledgeAllAlertsResponse acknowledgeAllAlerts(UUID userId) {
        int updatedCount = watchlistAlertRepository.acknowledgeAllByUserId(userId);
        return new AcknowledgeAllAlertsResponse(updatedCount);
    }

    @Transactional
    public void deleteAlert(UUID userId, UUID alertId) {
        WatchlistAlert alert = watchlistAlertRepository.findByIdAndUserId(alertId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Watchlist alert not found."));
        watchlistAlertRepository.delete(alert);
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

    private static WatchlistAlertDto toAlertDto(WatchlistAlert entity) {
        return new WatchlistAlertDto(
                entity.getId(),
                entity.getAlertType(),
                entity.getSeverity(),
                entity.getSourceRefId(),
                entity.getTitle(),
                entity.getMessage(),
                entity.getObservedValue(),
                entity.getThresholdValue(),
                entity.isAcknowledged(),
                entity.getCreatedAt()
        );
    }
}
