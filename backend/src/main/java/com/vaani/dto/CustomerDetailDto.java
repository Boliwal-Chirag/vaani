package com.vaani.dto;

import java.util.List;

public record CustomerDetailDto(
        String id,
        String name,
        String phone,
        long outstandingBalance,
        List<LedgerEntryDto> ledger
) {}
