package com.terranova.dto.response;

import com.terranova.model.Booking;
import com.terranova.model.BookingStatus;
import com.terranova.model.ConnectorType;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;

import java.time.LocalDateTime;

/**
 * Booking as returned to its owner or an admin (the only audiences that ever receive bookings,
 * so {@code checkInCode} is always included). Build it via {@code BookingMapper} so the session is live.
 */
public record BookingResponse(
        String id,
        String userId,
        String userName,
        String userEmail,
        String stationId,
        String stationName,
        String pointId,
        String pointNumber,
        ConnectorType connectorType,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int durationMinutes,
        double amount,
        BookingStatus status,
        PaymentStatus paymentStatus,
        PaymentMethod paymentMethod,
        String checkInCode,
        LocalDateTime checkedInAt,
        ChargingSessionResponse session,
        LocalDateTime createdAt) {

    public static BookingResponse from(Booking b, ChargingSessionResponse session) {
        return new BookingResponse(b.getId(), b.getUserId(), b.getUserName(), b.getUserEmail(),
                b.getStationId(), b.getStationName(), b.getPointId(), b.getPointNumber(), b.getConnectorType(),
                b.getStartTime(), b.getEndTime(), b.getDurationMinutes(), b.getAmount(),
                b.getStatus(), b.getPaymentStatus(), b.getPaymentMethod(), b.getCheckInCode(), b.getCheckedInAt(),
                session, b.getCreatedAt());
    }
}
