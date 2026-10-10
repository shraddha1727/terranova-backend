package com.terranova.exception;

import org.springframework.http.HttpStatus;

/** 401 - bad credentials or missing / invalid token. */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
