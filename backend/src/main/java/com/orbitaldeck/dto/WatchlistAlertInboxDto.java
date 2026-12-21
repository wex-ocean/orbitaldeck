package com.orbitaldeck.dto;

import java.util.List;

public record WatchlistAlertInboxDto(
        List<WatchlistAlertDto> alerts,
        long unacknowledgedCount
) {
}
