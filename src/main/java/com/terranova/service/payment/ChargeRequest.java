package com.terranova.service.payment;

import com.terranova.model.PaymentMethod;

/** Provider-neutral charge request. {@code simulateFailure} is only honoured by the mock gateway. */
public record ChargeRequest(String bookingId, String userId, double amount, PaymentMethod method,
                            boolean simulateFailure) {
}
