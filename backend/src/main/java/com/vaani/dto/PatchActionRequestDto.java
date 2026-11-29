package com.vaani.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PatchActionRequestDto(
        PatchProposal proposal
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PatchProposal(
            PatchCustomer customer,
            List<PatchItem> items,
            Integer totalAmount,
            Integer paidAmount,
            Integer amount,
            String method,
            String paymentMethod,
            Integer balanceAmount,
            Integer balanceAfter,
            String title,
            String dueAt,
            String type,
            String settlesTaskId,
            List<TaskProposalDto> tasks
    ) {
        public PatchProposal(
                PatchCustomer customer,
                List<PatchItem> items,
                Integer totalAmount,
                Integer paidAmount,
                String paymentMethod,
                Integer balanceAmount,
                Integer balanceAfter,
                List<TaskProposalDto> tasks
        ) {
            this(customer, items, totalAmount, paidAmount, null, null, paymentMethod, balanceAmount, balanceAfter, null, null, null, null, tasks);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PatchCustomer(
            String id,
            String name,
            Boolean isNew
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PatchItem(
            String productId,
            String productName,
            Integer quantity,
            Integer unitPrice,
            Integer lineTotal
    ) {}
}
