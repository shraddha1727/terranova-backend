package com.terranova.controller;

import com.terranova.dto.request.PaymentRequests.TopupRequest;
import com.terranova.dto.request.PaymentRequests.TopupVerifyRequest;
import com.terranova.dto.response.GatewayResponses.RazorpayOrderResponse;
import com.terranova.dto.response.GatewayResponses.WalletResponse;
import com.terranova.dto.response.GatewayResponses.WalletTopupResponse;
import com.terranova.security.AuthUser;
import com.terranova.service.PaymentService;
import com.terranova.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private final WalletService walletService;
    private final PaymentService paymentService;

    public WalletController(WalletService walletService, PaymentService paymentService) {
        this.walletService = walletService;
        this.paymentService = paymentService;
    }

    @GetMapping
    public WalletResponse wallet(@AuthenticationPrincipal AuthUser user) {
        return walletService.view(user.id());
    }

    @PostMapping("/topup/order")
    public ResponseEntity<RazorpayOrderResponse> topupOrder(@AuthenticationPrincipal AuthUser user,
                                                            @Valid @RequestBody TopupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.createTopupOrder(user.id(), req.amount()));
    }

    @PostMapping("/topup/verify")
    public WalletTopupResponse topupVerify(@AuthenticationPrincipal AuthUser user,
                                           @Valid @RequestBody TopupVerifyRequest req) {
        return paymentService.verifyTopup(user, req);
    }

    @PostMapping("/topup/mock")
    public WalletTopupResponse topupMock(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TopupRequest req) {
        return paymentService.mockTopup(user.id(), req.amount());
    }
}
