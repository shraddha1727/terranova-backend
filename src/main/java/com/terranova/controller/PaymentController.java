package com.terranova.controller;

import com.terranova.dto.request.MockPaymentRequest;
import com.terranova.dto.request.PaymentRequests.BookingIdRequest;
import com.terranova.dto.request.PaymentRequests.RazorpayVerifyRequest;
import com.terranova.dto.response.GatewayResponses.PaymentConfigResponse;
import com.terranova.dto.response.GatewayResponses.RazorpayOrderResponse;
import com.terranova.dto.response.PaymentResponse;
import com.terranova.security.AuthUser;
import com.terranova.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /** Which payment options this server offers. Never exposes the Razorpay secret. */
    @GetMapping("/config")
    public PaymentConfigResponse config() {
        return paymentService.config();
    }

    /** Always 201: the body's status tells SUCCESS vs FAILED (simulated decline). */
    @PostMapping("/mock")
    public ResponseEntity<PaymentResponse> mock(@AuthenticationPrincipal AuthUser user,
                                                @Valid @RequestBody MockPaymentRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.pay(user, req));
    }

    @PostMapping("/wallet")
    public ResponseEntity<PaymentResponse> wallet(@AuthenticationPrincipal AuthUser user,
                                                  @Valid @RequestBody BookingIdRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.payWithWallet(user, req.bookingId()));
    }

    @PostMapping("/razorpay/order")
    public ResponseEntity<RazorpayOrderResponse> razorpayOrder(@AuthenticationPrincipal AuthUser user,
                                                               @Valid @RequestBody BookingIdRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.createRazorpayOrder(user, req.bookingId()));
    }

    @PostMapping("/razorpay/verify")
    public ResponseEntity<PaymentResponse> razorpayVerify(@AuthenticationPrincipal AuthUser user,
                                                          @Valid @RequestBody RazorpayVerifyRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.verifyRazorpayPayment(user, req));
    }

    @GetMapping("/my")
    public List<PaymentResponse> my(@AuthenticationPrincipal AuthUser user) {
        return paymentService.myPayments(user.id());
    }
}
