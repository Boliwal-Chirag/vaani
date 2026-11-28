package com.vaani.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaskProposalDto(
        String type,
        String title,
        String dueAt,
        String customerId,
        Integer amount
) {}
