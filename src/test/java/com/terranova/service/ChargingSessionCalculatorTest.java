package com.terranova.service;

import com.terranova.dto.response.ChargingSessionResponse;
import com.terranova.model.ChargingSession;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class ChargingSessionCalculatorTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalDateTime START = LocalDateTime.of(2026, 10, 9, 12, 0);

    private static ChargingSessionCalculator at(LocalDateTime now) {
        return new ChargingSessionCalculator(Clock.fixed(now.atZone(ZONE).toInstant(), ZONE), 10);
    }

    /** 60 kW charger, 40 kWh battery from 30 % to 100 %, speed x10. Max energy = 28 kWh. */
    private static ChargingSession session() {
        ChargingSession s = new ChargingSession();
        s.setStartedAt(START);
        s.setStartSocPercent(30);
        s.setTargetSocPercent(100);
        s.setBatteryCapacityKwh(40);
        s.setPowerKw(60);
        s.setSpeedFactor(10);
        return s;
    }

    @Test
    void progressAfterOneRealMinute() {
        // simulated hours = 1/60 * 10 = 0.1667 h -> 60 * 0.9 * 0.1667 = 9.0 kWh -> SoC 30 + 22.5 = 52.5 -> 53 %
        ChargingSessionResponse v = at(START.plusMinutes(1)).view(session());
        assertThat(v.energyKwh()).isEqualTo(9.0);
        assertThat(v.currentSocPercent()).isEqualTo(53);
        assertThat(v.elapsedMinutes()).isEqualTo(1);
        assertThat(v.active()).isTrue();
        // remaining 19 kWh at 540 kWh per real hour = 2.11 min -> 3
        assertThat(v.estimatedMinutesLeft()).isEqualTo(3);
    }

    @Test
    void energyIsCappedAtTargetAndSessionBecomesInactive() {
        ChargingSessionResponse v = at(START.plusMinutes(10)).view(session());
        assertThat(v.energyKwh()).isEqualTo(28.0);
        assertThat(v.currentSocPercent()).isEqualTo(100);
        assertThat(v.active()).isFalse();
        assertThat(v.estimatedMinutesLeft()).isZero();
        // elapsed is frozen at the moment the target was reached (28 / 540 h = 3.1 min)
        assertThat(v.elapsedMinutes()).isEqualTo(3);
    }

    @Test
    void targetReachedAtIsComputedFromPowerAndSpeed() {
        assertThat(ChargingSessionCalculator.targetReachedAt(session()))
                .isEqualTo(START.plusSeconds(186).plusNanos(667_000_000));
        assertThat(at(START.plusSeconds(186)).isTargetReached(session())).isFalse();
        assertThat(at(START.plusSeconds(187)).isTargetReached(session())).isTrue();
    }

    @Test
    void stoppedSessionUsesFrozenEnergy() {
        ChargingSession s = session();
        s.setEndedAt(START.plusSeconds(30));
        s.setEnergyKwh(4.5);
        ChargingSessionResponse v = at(START.plusHours(5)).view(s);
        assertThat(v.energyKwh()).isEqualTo(4.5);
        assertThat(v.currentSocPercent()).isEqualTo(41); // 30 + 4.5/40*100 = 41.25
        assertThat(v.active()).isFalse();
        assertThat(v.endedAt()).isEqualTo(START.plusSeconds(30));
    }

    @Test
    void speedFactorOneIsRealTime() {
        ChargingSession s = session();
        s.setSpeedFactor(1);
        // 30 real minutes at 54 kW effective = 27 kWh
        assertThat(ChargingSessionCalculator.energyAt(s, START.plusMinutes(30))).isEqualTo(27.0);
    }
}
