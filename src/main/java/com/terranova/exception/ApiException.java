package com.terranova.exception;

import org.springframework.http.HttpStatus;

/**
 * Base class for all business exceptions. Each subclass fixes the HTTP status it maps to,
 * so services just throw a meaningful exception type and the global handler renders it.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
