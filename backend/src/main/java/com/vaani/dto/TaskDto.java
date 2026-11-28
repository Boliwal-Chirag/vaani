package com.vaani.dto;

public record TaskDto(
        String id,
        String type,
        String title,
        String dueAt,
        String status,
        String customerId,
        Integer amount,
        String prompt
) {}
