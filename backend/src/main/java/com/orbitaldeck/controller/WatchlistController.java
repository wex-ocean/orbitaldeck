package com.orbitaldeck.controller;

import com.orbitaldeck.dto.AcknowledgeAllAlertsResponse;
import com.orbitaldeck.dto.CreateWatchedEventRequest;
import com.orbitaldeck.dto.CreateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.UpdateWatchlistAsteroidRequest;
import com.orbitaldeck.dto.WatchedEventDto;
import com.orbitaldeck.dto.WatchlistAlertDto;
import com.orbitaldeck.dto.WatchlistAlertInboxDto;
import com.orbitaldeck.dto.WatchlistAsteroidDto;
import com.orbitaldeck.security.OrbitalUserPrincipal;
import com.orbitaldeck.service.WatchlistService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/watchlist")
@SecurityRequirement(name = "bearerAuth")
public class WatchlistController {

    private final WatchlistService watchlistService;

    public WatchlistController(WatchlistService watchlistService) {
        this.watchlistService = watchlistService;
    }

    @GetMapping("/asteroids")
    public List<WatchlistAsteroidDto> listAsteroids(
            @AuthenticationPrincipal OrbitalUserPrincipal principal
    ) {
        return watchlistService.listAsteroids(principal.userId());
    }

    @PostMapping("/asteroids")
    public ResponseEntity<WatchlistAsteroidDto> addAsteroid(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @Valid @RequestBody CreateWatchlistAsteroidRequest request
    ) {
        WatchlistAsteroidDto created = watchlistService.addAsteroid(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/asteroids/{id}")
    public WatchlistAsteroidDto updateAsteroid(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateWatchlistAsteroidRequest request
    ) {
        return watchlistService.updateAsteroid(principal.userId(), id, request);
    }

    @DeleteMapping("/asteroids/{id}")
    public ResponseEntity<Void> deleteAsteroid(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @PathVariable UUID id
    ) {
        watchlistService.deleteAsteroid(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/events")
    public List<WatchedEventDto> listEvents(
            @AuthenticationPrincipal OrbitalUserPrincipal principal
    ) {
        return watchlistService.listEvents(principal.userId());
    }

    @PostMapping("/events")
    public ResponseEntity<WatchedEventDto> addEvent(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @Valid @RequestBody CreateWatchedEventRequest request
    ) {
        WatchedEventDto created = watchlistService.addEvent(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/events/{id}")
    public ResponseEntity<Void> deleteEvent(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @PathVariable UUID id
    ) {
        watchlistService.deleteEvent(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/alerts")
    public WatchlistAlertInboxDto listAlerts(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @RequestParam(defaultValue = "false") boolean unacknowledgedOnly
    ) {
        return watchlistService.listAlerts(principal.userId(), unacknowledgedOnly);
    }

    @PatchMapping("/alerts/{id}/acknowledge")
    public WatchlistAlertDto acknowledgeAlert(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @PathVariable UUID id
    ) {
        return watchlistService.acknowledgeAlert(principal.userId(), id);
    }

    @PostMapping("/alerts/acknowledge-all")
    public AcknowledgeAllAlertsResponse acknowledgeAllAlerts(
            @AuthenticationPrincipal OrbitalUserPrincipal principal
    ) {
        return watchlistService.acknowledgeAllAlerts(principal.userId());
    }

    @DeleteMapping("/alerts/{id}")
    public ResponseEntity<Void> deleteAlert(
            @AuthenticationPrincipal OrbitalUserPrincipal principal,
            @PathVariable UUID id
    ) {
        watchlistService.deleteAlert(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }
}
