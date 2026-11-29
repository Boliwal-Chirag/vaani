package com.vaani.controller;

import com.vaani.dto.AssistantRequest;
import com.vaani.dto.AssistantResponse;
import com.vaani.dto.CancelResultDto;
import com.vaani.dto.ConfirmResultDto;
import com.vaani.dto.PatchActionRequestDto;
import com.vaani.dto.ProposedActionDto;
import com.vaani.service.AssistantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

    private final AssistantService assistantService;

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping("/commands")
    public AssistantResponse handleCommand(@Valid @RequestBody AssistantRequest request) {
        return assistantService.processCommand(request);
    }

    @PatchMapping("/actions/{id}")
    public ProposedActionDto patchAction(
            @PathVariable("id") String id,
            @RequestBody PatchActionRequestDto request
    ) {
        return assistantService.patchAction(id, request);
    }

    @PostMapping("/actions/{id}/confirm")
    public ConfirmResultDto confirmAction(@PathVariable("id") String id) {
        return assistantService.confirmAction(id);
    }

    @PostMapping("/actions/{id}/cancel")
    public CancelResultDto cancelAction(@PathVariable("id") String id) {
        return assistantService.cancelAction(id);
    }
}
