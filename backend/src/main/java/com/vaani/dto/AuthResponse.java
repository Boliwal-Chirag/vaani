package com.vaani.dto;

public record AuthResponse(String accessToken, String tokenType, long expiresIn, Account account) {
    public record Account(String id, String email, String businessId, String shopName) {}
}
