package com.vaani.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Malformed or invalid request"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Unknown ID"),
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "Stock too low at edit or confirm time"),
    ACTION_NOT_PENDING(HttpStatus.CONFLICT, "Action was already cancelled, or already executed"),
    LLM_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "The LLM or STT provider failed or timed out");

    private final HttpStatus httpStatus;
    private final String defaultMeaning;

    ErrorCode(HttpStatus httpStatus, String defaultMeaning) {
        this.httpStatus = httpStatus;
        this.defaultMeaning = defaultMeaning;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMeaning() {
        return defaultMeaning;
    }
}
