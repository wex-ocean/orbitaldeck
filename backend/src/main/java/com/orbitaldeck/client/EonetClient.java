package com.orbitaldeck.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.Map;

@HttpExchange
public interface EonetClient {

    @GetExchange("/api/v3/events/geojson")
    Map<String, Object> getEventsGeoJson(
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "days", required = false) Integer days,
            @RequestParam(name = "bbox", required = false) String bbox
    );
}
