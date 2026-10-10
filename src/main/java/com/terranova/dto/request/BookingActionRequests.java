package com.terranova.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** Request bodies for QR check-in and charging-session endpoints. */
public final class BookingActionRequests {

    private BookingActionRequests() {
    }

    public record CheckInRequest(@NotBlank String code) {
    }

    /** Both fields optional: defaults are a random 15-40 % start SoC and a 40 kWh battery. */
    public record SessionStartRequest(
            @Min(0) @Max(95) Integer startSocPercent,
            @DecimalMin("5") @DecimalMax("200") Double batteryCapacityKwh) {
    }
}
