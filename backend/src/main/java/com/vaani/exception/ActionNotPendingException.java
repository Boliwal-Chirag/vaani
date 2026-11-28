package com.vaani.exception;

public class ActionNotPendingException extends ApiException {
    public ActionNotPendingException(String message) {
        super(ErrorCode.ACTION_NOT_PENDING, message);
    }
}
