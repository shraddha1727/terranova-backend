package com.terranova.model;

import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Server-side record of a Razorpay order, so that /verify can check that the order belongs to
 * the caller and know what it was for (booking payment or wallet top-up) and how much.
 */
@Document("gateway_orders")
public class GatewayOrder extends BaseDocument {

    @Indexed(unique = true)
    private String orderId;
    private String userId;
    private GatewayOrderPurpose purpose;
    private String bookingId;
    private long amountPaise;
    private GatewayOrderStatus status = GatewayOrderStatus.CREATED;

    public double amountRupees() {
        return amountPaise / 100.0;
    }

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public GatewayOrderPurpose getPurpose() { return purpose; }
    public void setPurpose(GatewayOrderPurpose purpose) { this.purpose = purpose; }
    public String getBookingId() { return bookingId; }
    public void setBookingId(String bookingId) { this.bookingId = bookingId; }
    public long getAmountPaise() { return amountPaise; }
    public void setAmountPaise(long amountPaise) { this.amountPaise = amountPaise; }
    public GatewayOrderStatus getStatus() { return status; }
    public void setStatus(GatewayOrderStatus status) { this.status = status; }
}
