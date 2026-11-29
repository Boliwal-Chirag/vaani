package com.vaani.controller;

import com.vaani.ai.ConversationTurn;
import com.vaani.ai.GeminiClient;
import com.vaani.ai.LlmExtraction;
import com.vaani.config.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Profile("dev")
@RestController
@RequestMapping("/api/v1/dev")
public class DevController {

    private final GeminiClient geminiClient;

    public DevController(GeminiClient geminiClient) {
        this.geminiClient = geminiClient;
    }

    @PostMapping("/extract")
    public LlmExtraction extract(@Valid @RequestBody DevExtractRequest req) {
        String taskContext = req.taskContext() != null ? req.taskContext() : "none";
        return geminiClient.extract(req.message(), taskContext, List.of(), TenantContext.businessId());
    }

    public record DevExtractRequest(
            @NotBlank String message,
            String taskId,
            String taskContext
    ) {}
}
