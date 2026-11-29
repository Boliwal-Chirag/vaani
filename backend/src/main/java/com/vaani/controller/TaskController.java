package com.vaani.controller;

import com.vaani.dto.TaskDto;
import com.vaani.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tasks")
@Tag(name = "Tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @Operation(summary = "List tasks by status (PENDING default), sorted by dueAt asc")
    public List<TaskDto> list(
            @RequestParam(defaultValue = "PENDING") String status) {
        return taskService.findByStatus(status);
    }

    @GetMapping("/due")
    @Operation(summary = "List pending tasks with dueAt <= now (backend clock)")
    public List<TaskDto> due() {
        return taskService.findDue();
    }

    @PostMapping("/{id}/complete")
    @Operation(summary = "Complete a GENERAL or SUPPLIER_CALL task")
    public TaskDto complete(@PathVariable String id) {
        return taskService.complete(id);
    }
}
