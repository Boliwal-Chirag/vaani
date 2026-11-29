package com.vaani.service;

import com.vaani.config.TenantContext;
import com.vaani.dto.TaskDto;
import com.vaani.entity.Task;
import com.vaani.exception.ResourceNotFoundException;
import com.vaani.exception.ValidationException;
import com.vaani.repository.TaskRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private final TaskRepository taskRepo;
    private final Clock clock;

    public TaskService(TaskRepository taskRepo, Clock clock) {
        this.taskRepo = taskRepo;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TaskDto> findByStatus(String status) {
        if (!"PENDING".equals(status) && !"DONE".equals(status)) {
            throw new ValidationException("status must be PENDING or DONE, got: " + status);
        }
        return taskRepo.findByBusinessIdAndStatusOrderByDueAtAsc(TenantContext.businessId(), status)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TaskDto> findDue() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return taskRepo.findDueTasks(TenantContext.businessId(), now)
                .stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Complete a GENERAL or SUPPLIER_CALL task.
     * PAYMENT_FOLLOWUP tasks can only be closed via a confirmed RECORD_PAYMENT action.
     */
    @Transactional
    public TaskDto complete(String id) {
        Task t = taskRepo.findOwnedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found: " + id));

        if ("PAYMENT_FOLLOWUP".equals(t.getType())) {
            throw new ValidationException(
                    "PAYMENT_FOLLOWUP tasks can only be closed by confirming a payment");
        }

        if (!"GENERAL".equals(t.getType()) && !"SUPPLIER_CALL".equals(t.getType())) {
            throw new ValidationException("Only GENERAL and SUPPLIER_CALL tasks can be completed directly");
        }

        if ("DONE".equals(t.getStatus())) {
            // Already done — idempotent
            return toDto(t);
        }

        t.setStatus("DONE");
        return toDto(taskRepo.save(t));
    }

    public TaskDto toDto(Task t) {
        String prompt = null;
        if ("PAYMENT_FOLLOWUP".equals(t.getType())) {
            String custName = t.getCustomer() != null ? t.getCustomer().getName() : "Customer";
            int amount = t.getAmount() != null ? t.getAmount() : 0;
            prompt = "Did " + custName + " pay ₹" + formatMoney(amount) + "?";
        }

        return new TaskDto(
                t.getId(),
                t.getType(),
                t.getTitle(),
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                        t.getDueAt().atZoneSameInstant(clock.getZone())),
                t.getStatus(),
                t.getCustomer() != null ? t.getCustomer().getId() : null,
                t.getAmount(),
                prompt
        );
    }

    private String formatMoney(int amount) {
        return java.text.NumberFormat.getNumberInstance(java.util.Locale.US).format(amount);
    }
}
