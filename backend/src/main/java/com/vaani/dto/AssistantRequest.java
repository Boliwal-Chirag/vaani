package com.vaani.dto;

import jakarta.validation.constraints.NotBlank;

public record AssistantRequest(
        String conversationId,
        @NotBlank String message,
        String taskId
) {}
