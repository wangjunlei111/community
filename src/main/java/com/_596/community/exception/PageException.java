package com._596.community.exception;

import lombok.Getter;

@Getter
public class PageException extends RuntimeException {
    private final ErrorCode errorCode;

    public PageException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
