package com.vaani.dto;

import java.util.List;

public record ProposedActionDto(
        String actionId,
        String status,
        String intent,
        List<WarningDto> warnings,
        Object proposal
) {}
