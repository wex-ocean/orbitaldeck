package com.orbitaldeck.service;

import com.orbitaldeck.dto.MarsGalleryDto;
import com.orbitaldeck.dto.TelemetryEnvelope;

public interface MarsImageryGateway {

    TelemetryEnvelope<MarsGalleryDto> getMarsPhotos(
            String rover,
            Integer sol,
            String earthDate,
            String camera
    );
}
