package com.terranova.service;

import com.terranova.model.Booking;
import com.terranova.model.NotificationType;
import com.terranova.model.Payment;
import com.terranova.model.PaymentMethod;
import com.terranova.model.PaymentStatus;
import com.terranova.repository.PaymentRepository;
import com.terranova.service.RefundService.Destination;
import com.terranova.service.payment.CheckoutGateway;
import com.terranova.service.payment.DirectChargeGateway;
import com.terranova.service.payment.GatewayResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundServiceTest {

    @Mock PaymentRepository paymentRepository;
    @Mock WalletService walletService;
    @Mock CheckoutGateway razorpay;
    @Mock DirectChargeGateway mock;
    @Mock NotificationService notificationService;

    private RefundService service;
    private Booking booking;

    @BeforeEach
    void setUp() {
        service = new RefundService(paymentRepository, walletService, razorpay, mock, notificationService);
        booking = new Booking();
        booking.setId("b1");
        booking.setUserId("u1");
        booking.setStationName("Terranova BKC");
        booking.setAmount(150.0);
        booking.setPaymentStatus(PaymentStatus.SUCCESS);
    }

    private Payment paid(PaymentMethod method) {
        Payment p = new Payment();
        p.setId("pay1");
        p.setBookingId("b1");
        p.setUserId("u1");
        p.setAmount(150.0);
        p.setMethod(method);
        p.setTransactionRef("TNV-20261009-ABCDEF");
        p.setGatewayPaymentId(method == PaymentMethod.RAZORPAY ? "pay_RZP1" : null);
        p.setStatus(PaymentStatus.SUCCESS);
        when(paymentRepository.findFirstByBookingIdAndStatus("b1", PaymentStatus.SUCCESS)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void walletPaymentIsCreditedBackToWallet() {
        Payment p = paid(PaymentMethod.WALLET);
        when(walletService.hasDebitFor("u1", "b1")).thenReturn(true);

        assertThat(service.refund(booking)).isEqualTo(Destination.WALLET);
        verify(walletService).credit(eq("u1"), eq(150.0), anyString(), eq("b1"));
        verifyNoInteractions(razorpay, mock);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(notificationService).notify(eq("u1"), eq(NotificationType.REFUND), anyString(), contains("wallet"), eq("b1"));
    }

    @Test
    void legacyMockWalletPaymentWithoutDebitGoesThroughMockGateway() {
        paid(PaymentMethod.WALLET);
        when(walletService.hasDebitFor("u1", "b1")).thenReturn(false);
        when(mock.refund(anyString(), anyDouble())).thenReturn(GatewayResult.success("x"));

        assertThat(service.refund(booking)).isEqualTo(Destination.ORIGINAL_METHOD);
        verify(walletService, never()).credit(anyString(), anyDouble(), anyString(), anyString());
    }

    @Test
    void razorpayPaymentIsRefundedThroughRazorpay() {
        paid(PaymentMethod.RAZORPAY);
        when(razorpay.refund("pay_RZP1", 150.0)).thenReturn(GatewayResult.success("rfnd_1"));

        assertThat(service.refund(booking)).isEqualTo(Destination.RAZORPAY);
        verify(walletService, never()).credit(anyString(), anyDouble(), anyString(), anyString());
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void failedRazorpayRefundFallsBackToWalletAndSaysSo() {
        Payment p = paid(PaymentMethod.RAZORPAY);
        when(razorpay.refund("pay_RZP1", 150.0)).thenReturn(GatewayResult.failure(null, "network down"));

        assertThat(service.refund(booking)).isEqualTo(Destination.WALLET_FALLBACK);
        verify(walletService).credit(eq("u1"), eq(150.0), contains("Razorpay refund failed"), eq("b1"));
        verify(notificationService).notify(eq("u1"), eq(NotificationType.REFUND), anyString(),
                contains("credited to your Terranova wallet instead"), eq("b1"));
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void mockUpiPaymentIsRefundedThroughMockGateway() {
        paid(PaymentMethod.UPI);
        when(mock.refund("TNV-20261009-ABCDEF", 150.0)).thenReturn(GatewayResult.success("TNV-20261009-ABCDEF"));

        assertThat(service.refund(booking)).isEqualTo(Destination.ORIGINAL_METHOD);
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void unpaidBookingIsNotRefunded() {
        booking.setPaymentStatus(PaymentStatus.PENDING);
        assertThat(service.refund(booking)).isEqualTo(Destination.NONE);
        verifyNoInteractions(paymentRepository, walletService, razorpay, mock, notificationService);
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
    }
}
