package com.vaani.dto;

public record CustomerDto(
        String id,
        String name,
        String phone,
        long outstandingBalance
) {}
