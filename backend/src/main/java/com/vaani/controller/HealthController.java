package com.vaani.controller;

import com.vaani.dto.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Health", description = "System health check endpoint")
public class HealthController {

    @GetMapping("/health")
    @Operation(summary = "System health check", description = "Returns system health status")
    public HealthResponse health() {
        return new HealthResponse("ok");
    }
}
