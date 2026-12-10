package com.orbitaldeck.client;

import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;
import java.util.Map;

@HttpExchange
public interface NasaEpicClient {

    @GetExchange("/EPIC/api/natural")
    List<Map<String, Object>> getLatestNaturalImages();
}
