package com.orbitaldeck.controller;

import com.orbitaldeck.dto.ApodDto;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.service.ApodService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/apod")
public class ApodController {

    private final ApodService apodService;

    public ApodController(ApodService apodService) {
        this.apodService = apodService;
    }

    @GetMapping
    public TelemetryEnvelope<List<ApodDto>> getApod(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer count
    ) {
        return apodService.getApod(date, count);
    }
}
