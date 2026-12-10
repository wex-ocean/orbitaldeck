package com.orbitaldeck.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;
import java.util.Map;

@HttpExchange
public interface NasaApodClient {

    @GetExchange("/planetary/apod")
    Map<String, Object> getApodByDate(@RequestParam(name = "date", required = false) String date);

    @GetExchange("/planetary/apod")
    List<Map<String, Object>> getApodByCount(@RequestParam("count") int count);
}
