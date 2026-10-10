package com.terranova.exception;

import org.springframework.http.HttpStatus;

/** 503 - an optional integration (e.g. Razorpay) is not configured. */
public class ServiceUnavailableException extends ApiException {

    public ServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
