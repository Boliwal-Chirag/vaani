package com.vaani.exception;

public class LlmUnavailableException extends ApiException {
    public LlmUnavailableException(String message) {
        super(ErrorCode.LLM_UNAVAILABLE, message);
    }

    public LlmUnavailableException() {
        super(ErrorCode.LLM_UNAVAILABLE, "The AI service is temporarily unavailable. Please try again or type instead.");
    }
}
