package com.orbitaldeck.service;

import com.orbitaldeck.domain.AlertSeverity;
import com.orbitaldeck.domain.AlertType;
import com.orbitaldeck.domain.AppUser;
import com.orbitaldeck.domain.WatchlistAlert;
import com.orbitaldeck.domain.WatchlistAsteroid;
import com.orbitaldeck.dto.AcknowledgeAllAlertsResponse;
import com.orbitaldeck.dto.CreateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.UpdateWatchlistAsteroidRequest;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WatchlistServiceTest {

    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private WatchlistAsteroidRepository watchlistAsteroidRepository;
    @Mock
    private WatchedEonetEventRepository watchedEonetEventRepository;
    @Mock
    private WatchlistAlertRepository watchlistAlertRepository;

    private WatchlistService watchlistService;

    @BeforeEach
    void setUp() {
        watchlistService = new WatchlistService(
                appUserRepository,
                watchlistAsteroidRepository,
                watchedEonetEventRepository,
                watchlistAlertRepository
        );
    }

    @Test
    void addsAsteroidForAuthenticatedUser() {
        UUID userId = UUID.randomUUID();
        AppUser user = new AppUser("user@orbitaldeck.space", "hash", "Observer");
        user.setId(userId);

        when(watchlistAsteroidRepository.existsByUserIdAndNeoReferenceId(userId, "3542519")).thenReturn(false);
        when(appUserRepository.findById(userId)).thenReturn(Optional.of(user));
        when(watchlistAsteroidRepository.save(any(WatchlistAsteroid.class))).thenAnswer(inv -> {
            WatchlistAsteroid entity = inv.getArgument(0);
            entity.setId(UUID.randomUUID());
            entity.setCreatedAt(Instant.now());
            return entity;
        });

        WatchlistAsteroidDto dto = watchlistService.addAsteroid(
                userId,
                new CreateWatchlistAsteroidRequest("3542519", "2010 PK9", new BigDecimal("5.2500"), true)
        );

        assertThat(dto.neoReferenceId()).isEqualTo("3542519");
        assertThat(dto.notifyOnHazardous()).isTrue();
    }

    @Test
    void rejectsDuplicateWatchlistAsteroid() {
        UUID userId = UUID.randomUUID();
        when(watchlistAsteroidRepository.existsByUserIdAndNeoReferenceId(userId, "3542519")).thenReturn(true);

        assertThatThrownBy(() -> watchlistService.addAsteroid(
                userId,
                new CreateWatchlistAsteroidRequest("3542519", "2010 PK9", new BigDecimal("5.0000"), true)
        )).isInstanceOf(DuplicateWatchlistItemException.class);
    }

    @Test
    void rejectsDeletingAnotherUsersAsteroid() {
        UUID otherUserId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(watchlistAsteroidRepository.findByIdAndUserId(itemId, otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> watchlistService.deleteAsteroid(otherUserId, itemId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deletesOwnedWatchedEvent() {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        com.orbitaldeck.domain.WatchedEonetEvent event = new com.orbitaldeck.domain.WatchedEonetEvent();
        event.setId(itemId);
        when(watchedEonetEventRepository.findByIdAndUserId(itemId, userId)).thenReturn(Optional.of(event));

        watchlistService.deleteEvent(userId, itemId);

        verify(watchedEonetEventRepository).delete(event);
    }

    @Test
    void updatesPartialAsteroidThresholdAndPreservesExistingToggle() {
        UUID userId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        AppUser user = new AppUser("user@orbitaldeck.space", "hash", "Observer");
        user.setId(userId);
        WatchlistAsteroid entity = new WatchlistAsteroid(
                user, "3542519", "2010 PK9", new BigDecimal("5.0000"), true
        );
        entity.setId(itemId);
        entity.setCreatedAt(Instant.now());

        when(watchlistAsteroidRepository.findByIdAndUserId(itemId, userId)).thenReturn(Optional.of(entity));
        when(watchlistAsteroidRepository.save(entity)).thenReturn(entity);

        WatchlistAsteroidDto updated = watchlistService.updateAsteroid(
                userId,
                itemId,
                new UpdateWatchlistAsteroidRequest(new BigDecimal("2.5000"), null)
        );

        assertThat(updated.alertThresholdLunarDist()).isEqualByComparingTo("2.5000");
        assertThat(updated.notifyOnHazardous()).isTrue();
    }

    @Test
    void rejectsEmptyPatchPayloadWithBadRequest() {
        assertThatThrownBy(() -> watchlistService.updateAsteroid(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new UpdateWatchlistAsteroidRequest(null, null)
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsNonPositivePatchThresholdWithBadRequest() {
        assertThatThrownBy(() -> watchlistService.updateAsteroid(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new UpdateWatchlistAsteroidRequest(BigDecimal.ZERO, null)
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsUpdatingAnotherUsersAsteroidWithNotFound() {
        UUID otherUserId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        when(watchlistAsteroidRepository.findByIdAndUserId(itemId, otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> watchlistService.updateAsteroid(
                otherUserId,
                itemId,
                new UpdateWatchlistAsteroidRequest(new BigDecimal("3.0000"), false)
        )).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void managesAlertInboxOwnershipAcknowledgeAndDelete() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        AppUser user = new AppUser("user@orbitaldeck.space", "hash", "Observer");
        user.setId(userId);
        WatchlistAlert alert = new WatchlistAlert(
                user,
                AlertType.ASTEROID_PROXIMITY,
                AlertSeverity.WARNING,
                "3542519",
                "Close approach: (2010 PK9)",
                "Passes at 4.25 LD",
                "4.25 LD",
                "10.00 LD",
                "neo:3542519:prox:2026-12-22:10"
        );
        alert.setId(alertId);
        alert.setCreatedAt(Instant.now());

        when(watchlistAlertRepository.findAllByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(alert));
        when(watchlistAlertRepository.countByUserIdAndAcknowledgedFalse(userId)).thenReturn(1L);

        WatchlistAlertInboxDto inbox = watchlistService.listAlerts(userId, false);
        assertThat(inbox.alerts()).hasSize(1);
        assertThat(inbox.unacknowledgedCount()).isEqualTo(1L);

        when(watchlistAlertRepository.findByIdAndUserId(alertId, otherUserId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> watchlistService.acknowledgeAlert(otherUserId, alertId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> watchlistService.deleteAlert(otherUserId, alertId))
                .isInstanceOf(ResourceNotFoundException.class);

        when(watchlistAlertRepository.findByIdAndUserId(alertId, userId)).thenReturn(Optional.of(alert));
        when(watchlistAlertRepository.save(alert)).thenReturn(alert);

        WatchlistAlertDto acked = watchlistService.acknowledgeAlert(userId, alertId);
        assertThat(acked.acknowledged()).isTrue();

        when(watchlistAlertRepository.acknowledgeAllByUserId(userId)).thenReturn(2);
        AcknowledgeAllAlertsResponse bulkResp = watchlistService.acknowledgeAllAlerts(userId);
        assertThat(bulkResp.updatedCount()).isEqualTo(2);

        watchlistService.deleteAlert(userId, alertId);
        verify(watchlistAlertRepository).delete(alert);
    }
}
