package com.vaani.dto;

import java.util.List;

public record DashboardDto(
        long todaySales,
        long todayCollected,
        long totalOutstanding,
        List<ProductDto> lowStock,
        List<CustomerDto> topDebtors,
        int dueTaskCount
) {}
