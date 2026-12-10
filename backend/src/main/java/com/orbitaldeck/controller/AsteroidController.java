package com.orbitaldeck.controller;

import com.orbitaldeck.dto.AsteroidDetailDto;
import com.orbitaldeck.dto.AsteroidSummaryDto;
import com.orbitaldeck.dto.PagedResponse;
import com.orbitaldeck.dto.TelemetryEnvelope;
import com.orbitaldeck.service.NeoWsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/asteroids")
public class AsteroidController {

    private final NeoWsService neoWsService;

    public AsteroidController(NeoWsService neoWsService) {
        this.neoWsService = neoWsService;
    }

    @GetMapping("/feed")
    public TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>> getFeed(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean hazardousOnly,
            @RequestParam(defaultValue = "missDistance") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return neoWsService.getFeed(startDate, endDate, hazardousOnly, sortBy, sortDir, page, size);
    }

    @GetMapping("/{neoId}")
    public TelemetryEnvelope<AsteroidDetailDto> getAsteroidById(@PathVariable String neoId) {
        return neoWsService.getAsteroidDetail(neoId);
    }
}
