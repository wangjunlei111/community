package com._596.community.exception;

import org.springframework.http.HttpStatus;

/** A request failure with a message intended for the user. */
public class PageException extends RuntimeException {
    private final HttpStatus status;

    public PageException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
