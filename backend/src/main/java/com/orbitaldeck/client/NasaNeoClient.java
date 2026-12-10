package com.orbitaldeck.client;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.Map;

@HttpExchange
public interface NasaNeoClient {

    @GetExchange("/neo/rest/v1/feed")
    Map<String, Object> getFeed(
            @RequestParam("start_date") String startDate,
            @RequestParam("end_date") String endDate
    );

    @GetExchange("/neo/rest/v1/neo/{neoId}")
    Map<String, Object> getAsteroidById(@PathVariable("neoId") String neoId);
}
