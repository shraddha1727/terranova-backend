package com.terranova.dto.response;

import com.terranova.model.Payment;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentResponse(
        String id,
        String bookingId,
        String userId,
        String userName,
        String stationName,
        double amount,
        PaymentMethod method,
        String transactionRef,
        PaymentStatus status,
        LocalDateTime paymentDate,
        String gatewayOrderId,
        String gatewayPaymentId) {

    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getBookingId(), p.getUserId(), p.getUserName(),
                p.getStationName(), p.getAmount(), p.getMethod(), p.getTransactionRef(),
                p.getStatus(), p.getPaymentDate(), p.getGatewayOrderId(), p.getGatewayPaymentId());
    }
}
