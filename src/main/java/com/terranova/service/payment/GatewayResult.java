package com.terranova.service.payment;

/** Outcome of a gateway call. */
public record GatewayResult(boolean success, String transactionRef, String message) {

    public static GatewayResult success(String ref) {
        return new GatewayResult(true, ref, "OK");
    }

    public static GatewayResult failure(String ref, String message) {
        return new GatewayResult(false, ref, message);
    }
}
