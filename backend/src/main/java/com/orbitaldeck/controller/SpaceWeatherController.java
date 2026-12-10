package com.orbitaldeck.controller;

import com.orbitaldeck.dto.SpaceWeatherEventDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.service.DonkiService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/space-weather")
public class SpaceWeatherController {

    private final DonkiService donkiService;

    public SpaceWeatherController(DonkiService donkiService) {
        this.donkiService = donkiService;
    }

    @GetMapping
    public TelemetryEnvelope<List<SpaceWeatherEventDto>> getSpaceWeather(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return donkiService.getSpaceWeather(startDate, endDate);
    }
}
