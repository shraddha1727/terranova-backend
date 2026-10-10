package com.terranova.service;

import com.terranova.dto.response.ChargingSessionResponse;
import com.terranova.model.ChargingSession;
import com.terranova.util.MoneyUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Pure simulation maths for a charging session (no I/O):
 * <pre>
 * simulatedHours = realElapsedHours x speedFactor
 * energyKwh      = min(powerKw x 0.9 x simulatedHours, capacity x (target - startSoc) / 100)
 * currentSoc     = startSoc + energyKwh / capacity x 100
 * </pre>
 * The 0.9 factor models charger/cable losses. Once the energy cap is reached the session is complete.
 */
@Component
public class ChargingSessionCalculator {

    public static final double EFFICIENCY = 0.9;

    private final Clock clock;
    private final double defaultSpeed;

    public ChargingSessionCalculator(Clock clock, @Value("${app.session.speed:10}") double defaultSpeed) {
        this.clock = clock;
        this.defaultSpeed = defaultSpeed <= 0 ? 1 : defaultSpeed;
    }

    /** SESSION_SPEED captured into new sessions. */
    public double defaultSpeed() {
        return defaultSpeed;
    }

    public static double maxEnergyKwh(ChargingSession s) {
        return Math.max(0, s.getBatteryCapacityKwh() * (s.getTargetSocPercent() - s.getStartSocPercent()) / 100.0);
    }

    /** Energy delivered by the given moment (capped at the target). */
    public static double energyAt(ChargingSession s, LocalDateTime at) {
        if (s.getEnergyKwh() != null && !s.isActive()) {
            return s.getEnergyKwh();
        }
        LocalDateTime end = s.getEndedAt() != null && s.getEndedAt().isBefore(at) ? s.getEndedAt() : at;
        double realHours = Math.max(0, Duration.between(s.getStartedAt(), end).toMillis()) / 3_600_000.0;
        double simulatedHours = realHours * s.getSpeedFactor();
        return Math.min(s.getPowerKw() * EFFICIENCY * simulatedHours, maxEnergyKwh(s));
    }

    /** Real moment at which the target SoC is (or will be) reached. */
    public static LocalDateTime targetReachedAt(ChargingSession s) {
        double kwPerRealHour = s.getPowerKw() * EFFICIENCY * s.getSpeedFactor();
        if (kwPerRealHour <= 0) {
            return LocalDateTime.MAX;
        }
        long millis = Math.round(maxEnergyKwh(s) / kwPerRealHour * 3_600_000.0);
        return s.getStartedAt().plus(Duration.ofMillis(millis));
    }

    public boolean isTargetReached(ChargingSession s) {
        return s.isActive() && !LocalDateTime.now(clock).isBefore(targetReachedAt(s));
    }

    public ChargingSessionResponse view(ChargingSession s) {
        if (s == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        boolean reached = !now.isBefore(targetReachedAt(s));
        boolean active = s.isActive() && !reached;
        LocalDateTime end = !s.isActive() ? s.getEndedAt() : (reached ? targetReachedAt(s) : now);
        double energy = energyAt(s, end);
        double capacity = s.getBatteryCapacityKwh();
        int soc = capacity <= 0 ? s.getStartSocPercent()
                : (int) Math.min(s.getTargetSocPercent(),
                Math.round(s.getStartSocPercent() + energy / capacity * 100.0));
        long elapsed = Math.max(0, Duration.between(s.getStartedAt(), end).toMinutes());
        long left = 0;
        if (active) {
            double remainingKwh = maxEnergyKwh(s) - energy;
            double realHoursLeft = remainingKwh / (s.getPowerKw() * EFFICIENCY * s.getSpeedFactor());
            left = (long) Math.ceil(realHoursLeft * 60.0);
        }
        return new ChargingSessionResponse(s.getStartedAt(), s.isActive() ? null : s.getEndedAt(),
                s.getStartSocPercent(), soc, s.getTargetSocPercent(), capacity, s.getPowerKw(),
                MoneyUtils.round2(energy), elapsed, left, active);
    }
}
