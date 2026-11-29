package com.vaani.exception;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    private final String errorCode;
    private final HttpStatus status;

    public ApiException(String errorCode, String message, HttpStatus status) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    public ApiException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode.name();
        this.status = errorCode.getHttpStatus();
    }

    public ApiException(ErrorCode errorCode) {
        super(errorCode.getDefaultMeaning());
        this.errorCode = errorCode.name();
        this.status = errorCode.getHttpStatus();
    }

    public String getErrorCode() {
        return errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
