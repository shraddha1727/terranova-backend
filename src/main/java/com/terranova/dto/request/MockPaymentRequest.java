package com.terranova.dto.request;

import com.terranova.model.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** POST /api/payments/mock body. */
public record MockPaymentRequest(
        @NotBlank String bookingId,
        @NotNull PaymentMethod method,
        Boolean simulateFailure) {

    public boolean shouldFail() {
        return Boolean.TRUE.equals(simulateFailure);
    }
}
