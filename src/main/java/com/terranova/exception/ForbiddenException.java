package com.terranova.exception;

import org.springframework.http.HttpStatus;

/** 403 - authenticated but not allowed (wrong role, foreign resource, deactivated account). */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
