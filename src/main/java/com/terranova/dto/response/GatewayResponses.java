package com.terranova.dto.response;

import com.terranova.model.Notification;
import com.terranova.model.NotificationType;
import com.terranova.model.WalletTransaction;
import com.terranova.model.WalletTransactionType;

import java.time.LocalDateTime;
import java.util.List;

/** Response records for payment config, Razorpay orders, wallet and notifications. */
public final class GatewayResponses {

    private GatewayResponses() {
    }

    public record PaymentConfigResponse(boolean razorpayEnabled, String razorpayKeyId,
                                        boolean mockEnabled, boolean walletEnabled) {
    }

    public record Prefill(String name, String email, String contact) {
    }

    /** Everything a client needs to open Razorpay Checkout. {@code amount} is in paise. */
    public record RazorpayOrderResponse(String orderId, long amount, String currency, String keyId,
                                        String bookingId, String name, String description, Prefill prefill) {
    }

    public record WalletTransactionResponse(String id, WalletTransactionType type, double amount,
                                            String description, String reference, LocalDateTime createdAt) {
        public static WalletTransactionResponse from(WalletTransaction t) {
            return new WalletTransactionResponse(t.getId(), t.getType(), t.getAmount(), t.getDescription(),
                    t.getReference(), t.getCreatedAt());
        }
    }

    public record WalletResponse(double balance, List<WalletTransactionResponse> transactions) {
    }

    public record WalletTopupResponse(double balance, WalletTransactionResponse transaction) {
    }

    public record NotificationResponse(String id, String userId, NotificationType type, String title,
                                       String message, String bookingId, boolean read, LocalDateTime createdAt) {
        public static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getUserId(), n.getType(), n.getTitle(), n.getMessage(),
                    n.getBookingId(), n.isRead(), n.getCreatedAt());
        }
    }

    public record CountResponse(long count) {
    }
}
