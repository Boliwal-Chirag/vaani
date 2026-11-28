package com.vaani.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.SeedConfig;
import com.vaani.dto.ConfirmResultDto;
import com.vaani.dto.PatchActionRequestDto;
import com.vaani.dto.PaymentProposalDto;
import com.vaani.dto.ProposedActionDto;
import com.vaani.dto.TaskProposalDto;
import com.vaani.entity.AssistantAction;
import com.vaani.entity.AuditLog;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Payment;
import com.vaani.entity.Task;
import com.vaani.repository.AssistantActionRepository;
import com.vaani.repository.AuditLogRepository;
import com.vaani.repository.CustomerRepository;
import com.vaani.repository.PaymentRepository;
import com.vaani.repository.ProductRepository;
import com.vaani.repository.SaleItemRepository;
import com.vaani.repository.SaleRepository;
import com.vaani.repository.StockMovementRepository;
import com.vaani.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfirmPaymentAndTaskTest {

    @Mock
    private LlmService llmService;

    @Mock
    private CustomerRepository customerRepo;

    @Mock
    private ProductRepository productRepo;

    @Mock
    private TaskRepository taskRepo;

    @Mock
    private AssistantActionRepository assistantActionRepo;

    @Mock
    private SaleRepository saleRepo;

    @Mock
    private SaleItemRepository saleItemRepo;

    @Mock
    private PaymentRepository paymentRepo;

    @Mock
    private StockMovementRepository stockMovementRepo;

    @Mock
    private AuditLogRepository auditLogRepo;

    @Mock
    private CustomerService customerService;

    private NameResolver nameResolver;
    private Clock clock;
    private ObjectMapper objectMapper;
    private AssistantService assistantService;

    private Business business;
    private Customer rahul;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-28T10:00:00Z"), ClockConfig.ZONE_KOLKATA);
        nameResolver = new NameResolver();
        objectMapper = new ObjectMapper();

        assistantService = new AssistantService(
                llmService,
                nameResolver,
                customerRepo,
                productRepo,
                taskRepo,
                assistantActionRepo,
                saleRepo,
                saleItemRepo,
                paymentRepo,
                stockMovementRepo,
                auditLogRepo,
                customerService,
                clock,
                objectMapper
        );

        business = new Business();
        business.setId(SeedConfig.BIZ_ID);
        business.setName("Kirana Store");

        rahul = new Customer();
        rahul.setId("cust-rahul");
        rahul.setBusiness(business);
        rahul.setName("Rahul");
    }

    @Test
    @DisplayName("Confirm RECORD_PAYMENT with settlesTaskId marks task DONE and customer balance drops; second confirm is idempotent")
    void testConfirmPaymentMarksTaskDoneAndIsIdempotent() throws Exception {
        Task task8 = new Task();
        task8.setId("task-8");
        task8.setBusiness(business);
        task8.setType("PAYMENT_FOLLOWUP");
        task8.setTitle("Collect ₹1,000 from Rahul");
        task8.setStatus("PENDING");
        task8.setCustomer(rahul);
        task8.setAmount(1000);

        PaymentProposalDto proposal = new PaymentProposalDto(
                new PaymentProposalDto.CustomerRef("cust-rahul", "Rahul"),
                1000,
                "UPI",
                0,
                "task-8"
        );

        AssistantAction action = new AssistantAction(
                "act-789",
                "conv-1",
                "RECORD_PAYMENT",
                objectMapper.writeValueAsString(proposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );

        when(assistantActionRepo.findByIdForUpdate("act-789")).thenReturn(Optional.of(action));
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        when(taskRepo.findById("task-8")).thenReturn(Optional.of(task8));
        // After recording ₹1,000 payment, computed balance drops to 0
        when(customerService.computeBalance("cust-rahul")).thenReturn(0L);

        // 1. First confirm
        ConfirmResultDto firstResult = assistantService.confirmAction("act-789");

        assertThat(firstResult.actionId()).isEqualTo("act-789");
        assertThat(firstResult.status()).isEqualTo("EXECUTED");
        assertThat(firstResult.message()).isEqualTo("Payment of ₹1,000 recorded. Rahul's balance is ₹0.");
        assertThat(firstResult.result().saleId()).isNull();
        assertThat(firstResult.result().paymentId()).startsWith("pay-");
        assertThat(firstResult.result().customerBalance()).isEqualTo(0);
        assertThat(firstResult.result().taskIds()).isEmpty();

        // Verify task8 was marked DONE
        assertThat(task8.getStatus()).isEqualTo("DONE");
        verify(taskRepo).save(task8);

        // Verify payment saved with sale null and customer rahul
        ArgumentCaptor<Payment> paymentCaptor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepo, times(1)).save(paymentCaptor.capture());
        Payment savedPayment = paymentCaptor.getValue();
        assertThat(savedPayment.getSale()).isNull();
        assertThat(savedPayment.getCustomer().getId()).isEqualTo("cust-rahul");
        assertThat(savedPayment.getAmount()).isEqualTo(1000);
        assertThat(savedPayment.getMethod()).isEqualTo("UPI");

        // Verify audit log
        verify(auditLogRepo, times(1)).save(any(AuditLog.class));

        // 2. Second confirm with same ID
        ConfirmResultDto secondResult = assistantService.confirmAction("act-789");

        assertThat(secondResult.actionId()).isEqualTo("act-789");
        assertThat(secondResult.status()).isEqualTo("EXECUTED");
        assertThat(secondResult.result().paymentId()).isEqualTo(firstResult.result().paymentId());
        assertThat(secondResult.result().customerBalance()).isEqualTo(firstResult.result().customerBalance());

        // Verifying that after the second call, no new rows were saved
        verify(paymentRepo, times(1)).save(any(Payment.class));
        verify(taskRepo, times(1)).save(any(Task.class));
        verify(auditLogRepo, times(1)).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Confirm CREATE_TASK inserts task and returns ConfirmResult with taskIds")
    void testConfirmCreateTaskInsertsTask() throws Exception {
        TaskProposalDto proposal = new TaskProposalDto(
                "SUPPLIER_CALL",
                "Call supplier",
                "2026-11-29T09:00:00+05:30",
                null,
                null
        );

        AssistantAction action = new AssistantAction(
                "act-task-1",
                "conv-1",
                "CREATE_TASK",
                objectMapper.writeValueAsString(proposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );

        when(assistantActionRepo.findByIdForUpdate("act-task-1")).thenReturn(Optional.of(action));

        ConfirmResultDto result = assistantService.confirmAction("act-task-1");

        assertThat(result.actionId()).isEqualTo("act-task-1");
        assertThat(result.status()).isEqualTo("EXECUTED");
        assertThat(result.message()).isEqualTo("Task created.");
        assertThat(result.result().taskIds()).hasSize(1);
        assertThat(result.result().saleId()).isNull();
        assertThat(result.result().paymentId()).isNull();

        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepo).save(taskCaptor.capture());
        Task savedTask = taskCaptor.getValue();
        assertThat(savedTask.getType()).isEqualTo("SUPPLIER_CALL");
        assertThat(savedTask.getTitle()).isEqualTo("Call supplier");
        assertThat(savedTask.getStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("PATCH RECORD_PAYMENT: amount and method editable; recomputes balanceAfter")
    void testPatchRecordPaymentRecomputesBalanceAfter() throws Exception {
        PaymentProposalDto proposal = new PaymentProposalDto(
                new PaymentProposalDto.CustomerRef("cust-rahul", "Rahul"),
                500,
                "CASH",
                500,
                "task-8"
        );

        AssistantAction action = new AssistantAction(
                "act-789",
                "conv-1",
                "RECORD_PAYMENT",
                objectMapper.writeValueAsString(proposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );

        when(assistantActionRepo.findById("act-789")).thenReturn(Optional.of(action));
        // Current outstanding balance is 1000
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);

        // Client edits amount to 800 and method to "UPI"
        PatchActionRequestDto patchRequest = new PatchActionRequestDto(
                new PatchActionRequestDto.PatchProposal(
                        null,
                        null,
                        null,
                        null,
                        800,
                        "UPI",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null
                )
        );

        ProposedActionDto patched = assistantService.patchAction("act-789", patchRequest);

        assertThat(patched.actionId()).isEqualTo("act-789");
        assertThat(patched.intent()).isEqualTo("RECORD_PAYMENT");
        PaymentProposalDto updated = (PaymentProposalDto) patched.proposal();
        assertThat(updated.amount()).isEqualTo(800);
        assertThat(updated.method()).isEqualTo("UPI");
        // balanceAfter: 1000 - 800 = 200
        assertThat(updated.balanceAfter()).isEqualTo(200);
        assertThat(updated.settlesTaskId()).isEqualTo("task-8");
        // Partial payment warning present
        assertThat(patched.warnings()).anyMatch(w -> "PARTIAL_PAYMENT".equals(w.code()));

        verify(assistantActionRepo).save(action);
    }

    @Test
    @DisplayName("PATCH CREATE_TASK: title and dueAt editable")
    void testPatchCreateTaskUpdatesTitleAndDueAt() throws Exception {
        TaskProposalDto proposal = new TaskProposalDto(
                "GENERAL",
                "Original title",
                "2026-11-29T09:00:00+05:30",
                null,
                null
        );

        AssistantAction action = new AssistantAction(
                "act-task-1",
                "conv-1",
                "CREATE_TASK",
                objectMapper.writeValueAsString(proposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );

        when(assistantActionRepo.findById("act-task-1")).thenReturn(Optional.of(action));

        PatchActionRequestDto patchRequest = new PatchActionRequestDto(
                new PatchActionRequestDto.PatchProposal(
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "Updated title",
                        "2026-11-30T15:00:00+05:30",
                        null,
                        null,
                        null
                )
        );

        ProposedActionDto patched = assistantService.patchAction("act-task-1", patchRequest);

        assertThat(patched.actionId()).isEqualTo("act-task-1");
        assertThat(patched.intent()).isEqualTo("CREATE_TASK");
        TaskProposalDto updated = (TaskProposalDto) patched.proposal();
        assertThat(updated.title()).isEqualTo("Updated title");
        assertThat(updated.dueAt()).isEqualTo("2026-11-30T15:00:00+05:30");
        assertThat(updated.type()).isEqualTo("GENERAL");

        verify(assistantActionRepo).save(action);
    }
}
