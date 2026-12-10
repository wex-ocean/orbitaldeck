package com.orbitaldeck.controller;

import com.orbitaldeck.dto.MarsGalleryDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.service.MarsImageryGateway;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/mars")
public class MarsController {

    private final MarsImageryGateway marsImageryGateway;

    public MarsController(MarsImageryGateway marsImageryGateway) {
        this.marsImageryGateway = marsImageryGateway;
    }

    @GetMapping("/photos")
    public TelemetryEnvelope<MarsGalleryDto> getMarsPhotos(
            @RequestParam(required = false) String rover,
            @RequestParam(required = false) Integer sol,
            @RequestParam(required = false) String earthDate,
            @RequestParam(required = false) String camera
    ) {
        return marsImageryGateway.getMarsPhotos(rover, sol, earthDate, camera);
    }
}
