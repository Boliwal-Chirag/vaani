package com.vaani.dto;

public record ApiErrorResponse(ErrorDetail error) {
    public static ApiErrorResponse of(String code, String message) {
        return new ApiErrorResponse(new ErrorDetail(code, message));
    }
}
