package com.terranova.exception;

import org.springframework.http.HttpStatus;

/** 502 - the external payment gateway returned an error. */
public class GatewayException extends ApiException {

    public GatewayException(String message) {
        super(HttpStatus.BAD_GATEWAY, message);
    }
}
