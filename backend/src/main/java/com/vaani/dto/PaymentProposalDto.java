package com.vaani.dto;

public record PaymentProposalDto(
        CustomerRef customer,
        int amount,
        String method,
        int balanceAfter,
        String settlesTaskId
) {
    public record CustomerRef(String id, String name) {}
}
