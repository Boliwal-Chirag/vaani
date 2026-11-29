package com.vaani.dto;

import java.util.List;

public record SaleProposalDto(
        CustomerRef customer,
        List<ItemRef> items,
        int totalAmount,
        int paidAmount,
        String paymentMethod,
        int balanceAmount,
        List<TaskProposalDto> tasks
) {
    public record CustomerRef(String id, String name, boolean isNew) {}
    public record ItemRef(String productId, String productName, int quantity, int unitPrice, int lineTotal) {}
}
