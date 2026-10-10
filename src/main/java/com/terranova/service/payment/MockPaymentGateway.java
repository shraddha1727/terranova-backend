package com.terranova.service.payment;

import org.springframework.stereotype.Component;

/**
 * Simulated payment provider for demos: always succeeds unless the client asks it to fail.
 * Always enabled, needs no configuration.
 */
@Component
public class MockPaymentGateway implements DirectChargeGateway {

    private final TransactionRefGenerator refGenerator;

    public MockPaymentGateway(TransactionRefGenerator refGenerator) {
        this.refGenerator = refGenerator;
    }

    @Override
    public String providerName() {
        return "MOCK";
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public GatewayResult charge(ChargeRequest request) {
        String ref = refGenerator.next();
        if (request.simulateFailure()) {
            return GatewayResult.failure(ref, "Payment declined (simulated)");
        }
        return GatewayResult.success(ref);
    }

    @Override
    public GatewayResult refund(String providerPaymentRef, double amount) {
        return GatewayResult.success(providerPaymentRef);
    }
}
