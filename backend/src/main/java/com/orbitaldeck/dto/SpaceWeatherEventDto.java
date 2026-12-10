package com.orbitaldeck.dto;

import java.util.List;

public record SpaceWeatherEventDto(
        String id,
        String type,
        String peakTime,
        String endTime,
        String classType,
        String sourceLocation,
        Integer activeRegionNum,
        List<String> linkedEvents
) {
}
