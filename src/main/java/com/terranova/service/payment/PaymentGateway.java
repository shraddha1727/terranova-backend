package com.terranova.service.payment;

/**
 * Abstraction over a payment provider. Two styles of provider exist:
 * <ul>
 *   <li>{@link DirectChargeGateway} - charged synchronously by the server ({@link MockPaymentGateway});</li>
 *   <li>{@link CheckoutGateway} - the client completes payment in the provider's checkout UI and the server
 *       creates the order and verifies the signed result ({@link RazorpayPaymentGateway}).</li>
 * </ul>
 * Services depend on these interfaces, never on a concrete provider, so new providers can be plugged in.
 */
public interface PaymentGateway {

    /** Short provider identifier, e.g. "MOCK" or "RAZORPAY". */
    String providerName();

    /** Whether the provider is configured and usable. */
    boolean isEnabled();

    /**
     * Refunds a previously successful payment in full.
     *
     * @param providerPaymentRef the provider's payment reference (transactionRef for mock, payment id for Razorpay)
     */
    GatewayResult refund(String providerPaymentRef, double amount);
}
