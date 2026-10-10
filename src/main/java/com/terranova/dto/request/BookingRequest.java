package com.terranova.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** POST /api/bookings body. Multiple-of-15 and future-start rules are enforced in BookingService. */
public record BookingRequest(
        @NotBlank String pointId,
        @NotNull LocalDateTime startTime,
        @NotNull @Min(30) @Max(240) Integer durationMinutes) {
}
