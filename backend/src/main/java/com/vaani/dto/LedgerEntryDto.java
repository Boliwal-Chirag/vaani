package com.vaani.dto;

public record LedgerEntryDto(
        String id,
        String date,
        String type,
        String description,
        int amount,
        int balanceAfter
) {}
