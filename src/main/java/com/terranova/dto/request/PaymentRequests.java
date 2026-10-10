package com.terranova.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Request bodies for Razorpay, wallet payment and wallet top-up endpoints. */
public final class PaymentRequests {

    private PaymentRequests() {
    }

    /** {bookingId} - used by /payments/razorpay/order and /payments/wallet. */
    public record BookingIdRequest(@NotBlank String bookingId) {
    }

    public record RazorpayVerifyRequest(
            @NotBlank String bookingId,
            @NotBlank String razorpayOrderId,
            @NotBlank String razorpayPaymentId,
            @NotBlank String razorpaySignature) {
    }

    public record TopupRequest(
            @NotNull @DecimalMin("100") @DecimalMax("10000") Double amount) {
    }

    public record TopupVerifyRequest(
            @NotBlank String razorpayOrderId,
            @NotBlank String razorpayPaymentId,
            @NotBlank String razorpaySignature) {
    }
}
