package com.vaani.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record AssistantResponse(
        String conversationId,
        String kind,
        String reply,
        @JsonInclude(JsonInclude.Include.ALWAYS)
        ProposedActionDto action
) {}
