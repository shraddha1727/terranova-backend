package com.terranova.service.payment;

import java.util.Map;

/** A provider with a client-side checkout: server creates an order, client pays, server verifies the signature. */
public interface CheckoutGateway extends PaymentGateway {

    /** Public key id sent to clients to open the checkout (never the secret). */
    String keyId();

    /** Creates a provider order for the given amount in paise. */
    CheckoutOrder createOrder(long amountPaise, String receipt, Map<String, String> notes);

    /** Verifies the signature returned by the checkout for (orderId, paymentId). */
    boolean verifySignature(String orderId, String paymentId, String signature);

    record CheckoutOrder(String orderId, long amountPaise, String currency) {
    }
}
