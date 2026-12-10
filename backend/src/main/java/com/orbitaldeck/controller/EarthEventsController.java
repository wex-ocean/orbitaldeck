package com.orbitaldeck.controller;

import com.orbitaldeck.dto.EonetFeatureCollectionDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.service.EonetService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/earth-events")
public class EarthEventsController {

    private final EonetService eonetService;

    public EarthEventsController(EonetService eonetService) {
        this.eonetService = eonetService;
    }

    @GetMapping
    public TelemetryEnvelope<EonetFeatureCollectionDto> getEarthEvents(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) String bbox
    ) {
        return eonetService.getEarthEvents(category, status, days, bbox);
    }
}
