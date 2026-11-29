package com.vaani.dto;

public record ProductDto(
        String id,
        String name,
        String unit,
        int price,
        int currentStock,
        int lowStockThreshold,
        boolean isLowStock
) {}
