package com.terranova.dto.response;

import java.time.LocalDateTime;

/** Live (computed) view of a charging session. */
public record ChargingSessionResponse(
        LocalDateTime startedAt,
        LocalDateTime endedAt,
        int startSocPercent,
        int currentSocPercent,
        int targetSocPercent,
        double batteryCapacityKwh,
        double powerKw,
        double energyKwh,
        long elapsedMinutes,
        long estimatedMinutesLeft,
        boolean active) {
}
