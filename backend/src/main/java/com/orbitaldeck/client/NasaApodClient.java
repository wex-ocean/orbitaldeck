package com.orbitaldeck.client;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;
import java.util.Map;

@HttpExchange
public interface NasaApodClient {

    @GetExchange("/apod-basic/{yyMMdd}")
    Map<String, Object> getApodByCode(@PathVariable("yyMMdd") String yyMMdd);

    @GetExchange("/apod-basic")
    List<Map<String, Object>> getRecentApods(
            @RequestParam("page") int page,
            @RequestParam("per_page") int perPage
    );
}
