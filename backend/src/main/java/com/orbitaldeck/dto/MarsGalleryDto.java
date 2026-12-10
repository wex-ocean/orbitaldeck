package com.orbitaldeck.dto;

import java.util.List;

public record MarsGalleryDto(
        String providerStatus,
        String notice,
        List<EpicImageDto> epicImages
) {
}
