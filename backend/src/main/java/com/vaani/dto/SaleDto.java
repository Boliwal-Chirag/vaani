package com.vaani.dto;

import java.util.List;

public record SaleDto(
        String id,
        String date,
        String customerId,
        String customerName,
        List<SaleItemDto> items,
        int totalAmount,
        int paidAmount,
        int balanceAmount
) {}
