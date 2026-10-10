package com.terranova.service;

import com.terranova.model.Booking;
import com.terranova.model.NotificationType;
import com.terranova.model.Payment;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;
import com.terranova.repository.PaymentRepository;
import com.terranova.service.payment.CheckoutGateway;
import com.terranova.service.payment.DirectChargeGateway;
import com.terranova.service.payment.GatewayResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Routes a booking refund to the right place, based on how it was paid:
 * WALLET -> credited back to the wallet; RAZORPAY -> Razorpay refund API, falling back to a wallet
 * credit if that fails; anything else (mock UPI/CARD) -> mock gateway refund.
 * In every case the payment and the booking's paymentStatus become REFUNDED and the user is notified.
 */
@Service
public class RefundService {

    public enum Destination { NONE, WALLET, RAZORPAY, WALLET_FALLBACK, ORIGINAL_METHOD }

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final PaymentRepository paymentRepository;
    private final WalletService walletService;
    private final CheckoutGateway checkoutGateway;
    private final DirectChargeGateway directGateway;
    private final NotificationService notificationService;

    public RefundService(PaymentRepository paymentRepository, WalletService walletService,
                         CheckoutGateway checkoutGateway, DirectChargeGateway directGateway,
                         NotificationService notificationService) {
        this.paymentRepository = paymentRepository;
        this.walletService = walletService;
        this.checkoutGateway = checkoutGateway;
        this.directGateway = directGateway;
        this.notificationService = notificationService;
    }

    /** Refunds a paid booking (mutates booking.paymentStatus; the caller saves the booking). */
    public Destination refund(Booking booking) {
        if (booking.getPaymentStatus() != PaymentStatus.SUCCESS) {
            return Destination.NONE;
        }
        booking.setPaymentStatus(PaymentStatus.REFUNDED);
        Payment payment = paymentRepository.findFirstByBookingIdAndStatus(booking.getId(), PaymentStatus.SUCCESS)
                .orElse(null);
        if (payment == null) {
            log.warn("Booking {} marked paid but no SUCCESS payment found; nothing to refund", booking.getId());
            return Destination.NONE;
        }
        String amountText = String.format(Locale.ROOT, "Rs. %.2f", payment.getAmount());
        String what = "your booking at " + booking.getStationName();
        Destination destination;
        String message;
        PaymentMethod method = payment.getMethod();
        if (method == PaymentMethod.WALLET && walletService.hasDebitFor(payment.getUserId(), booking.getId())) {
            walletService.credit(payment.getUserId(), payment.getAmount(),
                    "Refund: " + booking.getStationName(), booking.getId());
            destination = Destination.WALLET;
            message = amountText + " for " + what + " has been credited back to your Terranova wallet.";
        } else if (method == PaymentMethod.RAZORPAY) {
            GatewayResult result = checkoutGateway.refund(payment.getGatewayPaymentId(), payment.getAmount());
            if (result.success()) {
                destination = Destination.RAZORPAY;
                message = amountText + " for " + what + " has been refunded to your original payment method "
                        + "(Razorpay). It may take 5-7 working days to reflect.";
            } else {
                walletService.credit(payment.getUserId(), payment.getAmount(),
                        "Refund (Razorpay refund failed): " + booking.getStationName(), booking.getId());
                destination = Destination.WALLET_FALLBACK;
                message = "We could not refund " + amountText + " for " + what + " through Razorpay, so it has "
                        + "been credited to your Terranova wallet instead.";
            }
        } else {
            directGateway.refund(payment.getTransactionRef(), payment.getAmount());
            destination = Destination.ORIGINAL_METHOD;
            message = amountText + " for " + what + " has been refunded to your original payment method ("
                    + method + ").";
        }
        payment.setStatus(PaymentStatus.REFUNDED);
        paymentRepository.save(payment);
        notificationService.notify(booking.getUserId(), NotificationType.REFUND, "Refund processed", message,
                booking.getId());
        return destination;
    }

}
