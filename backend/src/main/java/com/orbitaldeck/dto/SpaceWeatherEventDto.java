package com.orbitaldeck.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record SpaceWeatherEventDto(
        String id,
        String type,
        String peakTime,
        String endTime,
        String classType,
        String sourceLocation,
        Integer activeRegionNum,
        List<String> linkedEvents,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double cmeSpeedKms,
        @JsonInclude(JsonInclude.Include.NON_NULL) Double cmeHalfAngleDeg,
        @JsonInclude(JsonInclude.Include.NON_NULL) String cmeType
) {

    public SpaceWeatherEventDto(
            String id,
            String type,
            String peakTime,
            String endTime,
            String classType,
            String sourceLocation,
            Integer activeRegionNum,
            List<String> linkedEvents
    ) {
        this(id, type, peakTime, endTime, classType, sourceLocation, activeRegionNum, linkedEvents, null, null, null);
    }
}
