package com.terranova.exception;

import org.springframework.http.HttpStatus;

/** 409 - state conflict (duplicate email, slot clash, delete with dependants). */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
