package com.vaani.service;

import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.MutableClock;
import com.vaani.config.SeedConfig;
import com.vaani.dto.DemoResponseDto;
import com.vaani.dto.TaskDto;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Task;
import com.vaani.exception.ResourceNotFoundException;
import com.vaani.exception.ValidationException;
import com.vaani.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemoServiceTest {

    @Mock
    private LlmService llmService;

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private DatabaseMetaData metaData;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private TaskRepository taskRepo;

    private MutableClock clock;
    private DemoService demoService;
    private TaskService taskService;

    private Business business;
    private Customer rahul;

    @BeforeEach
    void setUp() throws Exception {
        // Base clock set to Day 1: 2026-11-27T10:00:00+05:30
        Clock baseClock = Clock.fixed(Instant.parse("2026-11-27T04:30:00Z"), ClockConfig.ZONE_KOLKATA);
        clock = new MutableClock(baseClock, Duration.ZERO);

        demoService = new DemoService(clock, llmService, dataSource, jdbcTemplate);
        taskService = new TaskService(taskRepo, clock);

        business = new Business();
        business.setId(SeedConfig.BIZ_ID);
        business.setName("Kirana Store");

        rahul = new Customer();
        rahul.setId("cust-rahul");
        rahul.setBusiness(business);
        rahul.setName("Rahul");
    }

    @Test
    @DisplayName("advance-day moves clock by 24h and makes Rahul follow-up task appear in /tasks/due")
    void testAdvanceDayMakesRahulTaskDue() {
        // Rahul follow-up task due next day at 10:00: 2026-11-28T10:00:00+05:30
        OffsetDateTime dueAt = OffsetDateTime.parse("2026-11-28T10:00:00+05:30");
        Task rahulTask = new Task("task-rahul-followup", business, "PAYMENT_FOLLOWUP", "Collect ₹1,000 from Rahul",
                dueAt, "PENDING", rahul, 1000, null, "act-123");

        // Before advance-day: now is 2026-11-27T10:00:00+05:30 -> task is NOT due
        when(taskRepo.findDueTasks(eq(SeedConfig.BIZ_ID), any(OffsetDateTime.class)))
                .thenAnswer(inv -> {
                    OffsetDateTime currentNow = inv.getArgument(1);
                    if (!currentNow.isBefore(dueAt)) {
                        return List.of(rahulTask);
                    }
                    return List.of();
                });

        List<TaskDto> dueBefore = taskService.findDue();
        assertThat(dueBefore).isEmpty();

        // Act: Advance day by 24h
        DemoResponseDto response = demoService.advanceDay();

        assertThat(response.now()).isEqualTo("2026-11-28T10:00:00+05:30");

        // Now after advance-day: task IS due!
        List<TaskDto> dueAfter = taskService.findDue();
        assertThat(dueAfter).hasSize(1);
        TaskDto dueTask = dueAfter.get(0);
        assertThat(dueTask.id()).isEqualTo("task-rahul-followup");
        assertThat(dueTask.type()).isEqualTo("PAYMENT_FOLLOWUP");
        // Verify Task.prompt returns "Did Rahul pay ₹1,000?"
        assertThat(dueTask.prompt()).isEqualTo("Did Rahul pay ₹1,000?");
    }

    @Test
    @DisplayName("Task.prompt: PAYMENT_FOLLOWUP returns prompt with formatted thousands, null for other types")
    void testTaskPromptFormattedOnlyForPaymentFollowup() {
        Task paymentFollowup = new Task("task-1", business, "PAYMENT_FOLLOWUP", "Collect ₹10,000 from Rahul",
                OffsetDateTime.parse("2026-11-27T10:00:00+05:30"), "PENDING", rahul, 10000, null, null);
        Task supplierCall = new Task("task-2", business, "SUPPLIER_CALL", "Call supplier",
                OffsetDateTime.parse("2026-11-27T10:00:00+05:30"), "PENDING", null, null, null, null);
        Task generalTask = new Task("task-3", business, "GENERAL", "Clean store",
                OffsetDateTime.parse("2026-11-27T10:00:00+05:30"), "PENDING", null, null, null, null);

        TaskDto dto1 = taskService.toDto(paymentFollowup);
        TaskDto dto2 = taskService.toDto(supplierCall);
        TaskDto dto3 = taskService.toDto(generalTask);

        assertThat(dto1.prompt()).isEqualTo("Did Rahul pay ₹10,000?");
        assertThat(dto2.prompt()).isNull();
        assertThat(dto3.prompt()).isNull();
    }

    @Test
    @DisplayName("complete: GENERAL and SUPPLIER_CALL allowed; PAYMENT_FOLLOWUP throws 400; already DONE is idempotent")
    void testTaskCompleteBehaviors() {
        Task supplierCall = new Task("task-2", business, "SUPPLIER_CALL", "Call supplier",
                OffsetDateTime.parse("2026-11-27T10:00:00+05:30"), "PENDING", null, null, null, null);
        Task paymentFollowup = new Task("task-1", business, "PAYMENT_FOLLOWUP", "Collect ₹1,000 from Rahul",
                OffsetDateTime.parse("2026-11-27T10:00:00+05:30"), "PENDING", rahul, 1000, null, null);

        when(taskRepo.findById("task-2")).thenReturn(Optional.of(supplierCall));
        when(taskRepo.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Complete SUPPLIER_CALL
        TaskDto completed = taskService.complete("task-2");
        assertThat(completed.status()).isEqualTo("DONE");
        assertThat(supplierCall.getStatus()).isEqualTo("DONE");

        // 2. Already DONE -> same 200 idempotent response
        TaskDto completedAgain = taskService.complete("task-2");
        assertThat(completedAgain.status()).isEqualTo("DONE");

        // 3. PAYMENT_FOLLOWUP throws VALIDATION_ERROR (400)
        when(taskRepo.findById("task-1")).thenReturn(Optional.of(paymentFollowup));
        assertThatThrownBy(() -> taskService.complete("task-1"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("PAYMENT_FOLLOWUP tasks can only be closed by confirming a payment");

        // 4. Unknown id throws NOT_FOUND
        when(taskRepo.findById("unknown")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> taskService.complete("unknown"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("reset: wipes tables, re-runs seed, resets clock to zero, and clears conversation history")
    void testResetExecutesTruncateAndResetsClockAndHistory() throws Exception {
        clock.advance(Duration.ofDays(2));
        assertThat(clock.getOffset()).isEqualTo(Duration.ofDays(2));

        Statement statement = org.mockito.Mockito.mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);

        DemoResponseDto response = demoService.reset();

        // Clock offset reset to zero
        assertThat(clock.getOffset()).isEqualTo(Duration.ZERO);
        assertThat(response.now()).isEqualTo("2026-11-27T10:00:00+05:30");

        // Wipes business tables
        verify(jdbcTemplate).execute(anyString());

        // Clears conversation history
        verify(llmService).clearAllHistory();
    }
}
