package com.terranova.service.payment;

/** A provider the server can charge directly in one call. */
public interface DirectChargeGateway extends PaymentGateway {

    /** Charges the customer. Never throws for a declined payment; returns a failed result instead. */
    GatewayResult charge(ChargeRequest request);
}
