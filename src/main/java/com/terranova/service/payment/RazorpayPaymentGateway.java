package com.terranova.service.payment;

import com.terranova.exception.GatewayException;
import com.terranova.exception.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Razorpay (test or live mode) via its REST API - no SDK needed.
 * Enabled only when both RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET are configured.
 * The secret never leaves the server; clients only receive the key id.
 */
@Component
public class RazorpayPaymentGateway implements CheckoutGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentGateway.class);

    private final String keyId;
    private final String keySecret;
    private final RestClient restClient;

    public RazorpayPaymentGateway(@Value("${app.razorpay.key-id:}") String keyId,
                                  @Value("${app.razorpay.key-secret:}") String keySecret,
                                  @Value("${app.razorpay.base-url:https://api.razorpay.com/v1}") String baseUrl,
                                  RestClient.Builder builder) {
        this.keyId = keyId == null ? "" : keyId.trim();
        this.keySecret = keySecret == null ? "" : keySecret.trim();
        this.restClient = builder.baseUrl(baseUrl)
                .defaultHeaders(h -> {
                    if (isEnabled()) {
                        h.setBasicAuth(this.keyId, this.keySecret);
                    }
                })
                .build();
        log.info("Razorpay {}", isEnabled() ? "enabled (key " + this.keyId + ")" : "disabled (no RAZORPAY_KEY_ID/SECRET)");
    }

    @Override
    public String providerName() {
        return "RAZORPAY";
    }

    @Override
    public boolean isEnabled() {
        return !keyId.isEmpty() && !keySecret.isEmpty();
    }

    @Override
    public String keyId() {
        return isEnabled() ? keyId : null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public CheckoutOrder createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        requireEnabled();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        body.put("currency", "INR");
        body.put("receipt", receipt.length() > 40 ? receipt.substring(0, 40) : receipt);
        body.put("notes", notes);
        try {
            Map<String, Object> res = restClient.post().uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(Map.class);
            if (res == null || res.get("id") == null) {
                throw new GatewayException("Razorpay returned no order id");
            }
            return new CheckoutOrder((String) res.get("id"),
                    ((Number) res.getOrDefault("amount", amountPaise)).longValue(),
                    (String) res.getOrDefault("currency", "INR"));
        } catch (RestClientException e) {
            log.warn("Razorpay order creation failed: {}", e.getMessage());
            throw new GatewayException("Could not create Razorpay order: " + e.getMessage());
        }
    }

    @Override
    public boolean verifySignature(String orderId, String paymentId, String signature) {
        requireEnabled();
        return RazorpaySignature.verify(orderId, paymentId, signature, keySecret);
    }

    /** Full refund through POST /payments/{id}/refund. Returns a failed result instead of throwing. */
    @Override
    public GatewayResult refund(String providerPaymentRef, double amount) {
        if (!isEnabled()) {
            return GatewayResult.failure(null, "Razorpay is not configured");
        }
        try {
            Map<?, ?> res = restClient.post().uri("/payments/{id}/refund", providerPaymentRef)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", Math.round(amount * 100)))
                    .retrieve().body(Map.class);
            String refundId = res == null ? null : (String) res.get("id");
            return GatewayResult.success(refundId);
        } catch (RestClientException e) {
            log.warn("Razorpay refund for {} failed: {}", providerPaymentRef, e.getMessage());
            return GatewayResult.failure(null, e.getMessage());
        }
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw new ServiceUnavailableException(
                    "Razorpay is not configured on this server. Use wallet or mock payment instead.");
        }
    }
}
