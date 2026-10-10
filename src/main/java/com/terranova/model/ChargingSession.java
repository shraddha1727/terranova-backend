package com.terranova.model;

import java.time.LocalDateTime;

/**
 * Simulated charging session, embedded inside its {@link Booking}.
 * Only the inputs are stored; live values (energy, SoC, ETA) are computed on every read by
 * {@code ChargingSessionCalculator}. When the session ends, the delivered energy is frozen in {@link #energyKwh}.
 */
public class ChargingSession {

    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private int startSocPercent;
    private int targetSocPercent = 100;
    private double batteryCapacityKwh;
    private double powerKw;
    /** Simulation speed-up factor captured at start, so changing SESSION_SPEED does not make running sessions jump. */
    private double speedFactor = 1.0;
    /** Energy delivered, frozen when the session ends (null while active). */
    private Double energyKwh;

    public boolean isActive() {
        return endedAt == null;
    }

    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(LocalDateTime endedAt) { this.endedAt = endedAt; }
    public int getStartSocPercent() { return startSocPercent; }
    public void setStartSocPercent(int startSocPercent) { this.startSocPercent = startSocPercent; }
    public int getTargetSocPercent() { return targetSocPercent; }
    public void setTargetSocPercent(int targetSocPercent) { this.targetSocPercent = targetSocPercent; }
    public double getBatteryCapacityKwh() { return batteryCapacityKwh; }
    public void setBatteryCapacityKwh(double batteryCapacityKwh) { this.batteryCapacityKwh = batteryCapacityKwh; }
    public double getPowerKw() { return powerKw; }
    public void setPowerKw(double powerKw) { this.powerKw = powerKw; }
    public double getSpeedFactor() { return speedFactor; }
    public void setSpeedFactor(double speedFactor) { this.speedFactor = speedFactor; }
    public Double getEnergyKwh() { return energyKwh; }
    public void setEnergyKwh(Double energyKwh) { this.energyKwh = energyKwh; }
}
