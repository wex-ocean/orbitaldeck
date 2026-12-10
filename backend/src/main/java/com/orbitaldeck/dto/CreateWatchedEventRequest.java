package com.orbitaldeck.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateWatchedEventRequest(
        @NotBlank(message = "EONET event ID is required")
        @Size(max = 64, message = "EONET event ID must not exceed 64 characters")
        String eonetEventId,

        @NotBlank(message = "Event title is required")
        @Size(max = 255, message = "Event title must not exceed 255 characters")
        String title,

        @NotBlank(message = "Category ID is required")
        @Size(max = 64, message = "Category ID must not exceed 64 characters")
        String categoryId,

        @NotBlank(message = "Last seen status is required")
        @Size(max = 32, message = "Last seen status must not exceed 32 characters")
        String lastSeenStatus
) {
}
