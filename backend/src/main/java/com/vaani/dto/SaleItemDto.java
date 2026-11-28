package com.vaani.dto;

public record SaleItemDto(
        String productId,
        String productName,
        int quantity,
        int unitPrice,
        int lineTotal
) {}
