package com.orbitaldeck.dto;

import com.orbitaldeck.domain.AlertSeverity;
import com.orbitaldeck.domain.AlertType;

import java.time.Instant;
import java.util.UUID;

public record WatchlistAlertDto(
        UUID id,
        AlertType alertType,
        AlertSeverity severity,
        String sourceRefId,
        String title,
        String message,
        String observedValue,
        String thresholdValue,
        boolean acknowledged,
        Instant createdAt
) {
}
