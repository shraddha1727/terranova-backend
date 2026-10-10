package com.terranova.model;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * A reservation of a charging point for a time slot.
 * User / station / point display fields are denormalised (snapshotted) at booking time,
 * the usual MongoDB modelling choice that keeps reads and aggregations join-free.
 */
@Document("bookings")
@CompoundIndexes({
        @CompoundIndex(name = "point_start_idx", def = "{'pointId': 1, 'startTime': 1}"),
        @CompoundIndex(name = "user_start_idx", def = "{'userId': 1, 'startTime': -1}"),
        @CompoundIndex(name = "status_created_idx", def = "{'status': 1, 'createdAt': 1}")
})
public class Booking extends BaseDocument {

    /** Statuses that hold a slot (i.e. block other bookings on the same point). */
    public static final Set<BookingStatus> ACTIVE_STATUSES = EnumSet.of(
            BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN, BookingStatus.CHARGING);

    /** Statuses from which a booking may be cancelled. */
    public static final Set<BookingStatus> CANCELLABLE_STATUSES =
            EnumSet.of(BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED);

    private String userId;
    private String userName;
    private String userEmail;

    @Indexed
    private String stationId;
    private String stationName;

    private String pointId;
    private String pointNumber;
    private ConnectorType connectorType;

    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private int durationMinutes;
    private double amount;

    private BookingStatus status = BookingStatus.PENDING_PAYMENT;
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;
    private PaymentMethod paymentMethod;

    /** 8-char code shown as a QR on the user's ticket and scanned at the charger. Sparse: legacy bookings have none. */
    @Indexed(unique = true, sparse = true)
    private String checkInCode;
    private LocalDateTime checkedInAt;
    private ChargingSession session;
    /** Set once the 30-minute reminder has been sent. */
    private boolean reminderSent;

    /** True when this booking still reserves its slot at the given moment. */
    public boolean holdsSlot(LocalDateTime now, int pendingExpiryMinutes) {
        if (status == BookingStatus.PENDING_PAYMENT) {
            return !isPendingExpired(now, pendingExpiryMinutes);
        }
        return ACTIVE_STATUSES.contains(status);
    }

    /** Check-in is allowed from 15 minutes before the start until the end of the slot: [start - 15min, end). */
    public boolean isWithinCheckInWindow(LocalDateTime now, int earlyMinutes) {
        return !now.isBefore(startTime.minusMinutes(earlyMinutes)) && now.isBefore(endTime);
    }

    /** A PENDING_PAYMENT booking older than the expiry window is treated as expired. */
    public boolean isPendingExpired(LocalDateTime now, int pendingExpiryMinutes) {
        return status == BookingStatus.PENDING_PAYMENT
                && getCreatedAt() != null
                && getCreatedAt().plusMinutes(pendingExpiryMinutes).isBefore(now);
    }

    /** Half-open interval overlap: [startTime, endTime) vs [otherStart, otherEnd). */
    public boolean overlaps(LocalDateTime otherStart, LocalDateTime otherEnd) {
        return startTime.isBefore(otherEnd) && endTime.isAfter(otherStart);
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }
    public String getStationName() { return stationName; }
    public void setStationName(String stationName) { this.stationName = stationName; }
    public String getPointId() { return pointId; }
    public void setPointId(String pointId) { this.pointId = pointId; }
    public String getPointNumber() { return pointNumber; }
    public void setPointNumber(String pointNumber) { this.pointNumber = pointNumber; }
    public ConnectorType getConnectorType() { return connectorType; }
    public void setConnectorType(ConnectorType connectorType) { this.connectorType = connectorType; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }
    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }
    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }
    public BookingStatus getStatus() { return status; }
    public void setStatus(BookingStatus status) { this.status = status; }
    public PaymentStatus getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getCheckInCode() { return checkInCode; }
    public void setCheckInCode(String checkInCode) { this.checkInCode = checkInCode; }
    public LocalDateTime getCheckedInAt() { return checkedInAt; }
    public void setCheckedInAt(LocalDateTime checkedInAt) { this.checkedInAt = checkedInAt; }
    public ChargingSession getSession() { return session; }
    public void setSession(ChargingSession session) { this.session = session; }
    public boolean isReminderSent() { return reminderSent; }
    public void setReminderSent(boolean reminderSent) { this.reminderSent = reminderSent; }
}
