package com.vaani.dto;

import java.util.List;

public record ConfirmResultDto(
        String actionId,
        String status,
        String message,
        ResultDetails result
) {
    public record ResultDetails(
            String saleId,
            String paymentId,
            Integer customerBalance,
            List<String> taskIds
    ) {}
}
