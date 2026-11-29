package com.vaani.controller;

import com.vaani.dto.DemoResponseDto;
import com.vaani.service.DemoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("demo")
@RequestMapping({"/api/v1/demo", "/demo"})
@Tag(name = "Demo")
public class DemoController {

    private final DemoService demoService;

    public DemoController(DemoService demoService) {
        this.demoService = demoService;
    }

    @PostMapping("/advance-day")
    @Operation(summary = "Moves the backend clock forward 24h. Returns { now: ISODateTime }.")
    public DemoResponseDto advanceDay() {
        return demoService.advanceDay();
    }

    @PostMapping("/reset")
    @Operation(summary = "Wipes and reseeds the DB and resets the clock. Returns { now: ISODateTime }.")
    public DemoResponseDto reset() {
        return demoService.reset();
    }
}
