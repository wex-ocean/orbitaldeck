package com.orbitaldeck.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

import java.util.List;
import java.util.Map;

@HttpExchange
public interface NasaDonkiClient {

    @GetExchange("/DONKI/FLR")
    List<Map<String, Object>> getSolarFlares(
            @RequestParam(name = "startDate", required = false) String startDate,
            @RequestParam(name = "endDate", required = false) String endDate
    );

    @GetExchange("/DONKI/CME")
    List<Map<String, Object>> getCoronalMassEjections(
            @RequestParam(name = "startDate", required = false) String startDate,
            @RequestParam(name = "endDate", required = false) String endDate
    );

    @GetExchange("/DONKI/GST")
    List<Map<String, Object>> getGeomagneticStorms(
            @RequestParam(name = "startDate", required = false) String startDate,
            @RequestParam(name = "endDate", required = false) String endDate
    );
}
