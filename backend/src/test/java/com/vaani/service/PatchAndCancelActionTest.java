package com.vaani.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.SeedConfig;
import com.vaani.dto.CancelResultDto;
import com.vaani.dto.PatchActionRequestDto;
import com.vaani.dto.ProposedActionDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.dto.TaskProposalDto;
import com.vaani.entity.AssistantAction;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Product;
import com.vaani.exception.ActionNotPendingException;
import com.vaani.exception.InsufficientStockException;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatchAndCancelActionTest {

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
    private Product rice;
    private SaleProposalDto initialProposal;
    private AssistantAction pendingAction;

    @BeforeEach
    void setUp() throws Exception {
        clock = Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ClockConfig.ZONE_KOLKATA);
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

        rice = new Product();
        rice.setId("prod-rice");
        rice.setBusiness(business);
        rice.setName("Rice bag (25kg)");
        rice.setPrice(500);
        rice.setCurrentStock(40);
        rice.setLowStockThreshold(10);

        initialProposal = new SaleProposalDto(
                new SaleProposalDto.CustomerRef("cust-rahul", "Rahul", false),
                List.of(new SaleProposalDto.ItemRef("prod-rice", "Rice bag (25kg)", 5, 500, 2500)),
                2500,
                1500,
                "CASH",
                1000,
                List.of(
                        new TaskProposalDto("SUPPLIER_CALL", "Call supplier", "2026-11-28T09:00:00+05:30", null, null),
                        new TaskProposalDto("PAYMENT_FOLLOWUP", "Collect ₹1,000 from Rahul", "2026-11-28T10:00:00+05:30", "cust-rahul", 1000)
                )
        );

        pendingAction = new AssistantAction(
                "act-456",
                "conv-1",
                "RECORD_SALE",
                objectMapper.writeValueAsString(initialProposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );
    }

    @Test
    @DisplayName("PATCH: section 6.2 example (quantity 4 -> total 2000, balance 500, follow-up task recalculated)")
    void testPatchQuantity4RecalculatesTotalsAndFollowupTask() throws Exception {
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));

        PatchActionRequestDto patchRequest = new PatchActionRequestDto(
                new PatchActionRequestDto.PatchProposal(
                        new PatchActionRequestDto.PatchCustomer("cust-rahul", "Rahul", false),
                        List.of(new PatchActionRequestDto.PatchItem("prod-rice", "Rice bag (25kg)", 4, 500, 2500)),
                        null, // null = recalculate from catalog prices
                        1500,
                        "CASH",
                        1000,
                        null,
                        List.of() // empty list from client
                )
        );

        ProposedActionDto response = assistantService.patchAction("act-456", patchRequest);

        assertThat(response.actionId()).isEqualTo("act-456");
        assertThat(response.status()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(response.intent()).isEqualTo("RECORD_SALE");

        SaleProposalDto updatedProposal = (SaleProposalDto) response.proposal();
        assertThat(updatedProposal.items()).hasSize(1);
        assertThat(updatedProposal.items().get(0).quantity()).isEqualTo(4);
        assertThat(updatedProposal.items().get(0).unitPrice()).isEqualTo(500);
        assertThat(updatedProposal.items().get(0).lineTotal()).isEqualTo(2000);
        assertThat(updatedProposal.totalAmount()).isEqualTo(2000);
        assertThat(updatedProposal.paidAmount()).isEqualTo(1500);
        assertThat(updatedProposal.balanceAmount()).isEqualTo(500);

        // Follow-up task recalculated to 500
        TaskProposalDto followupTask = updatedProposal.tasks().stream()
                .filter(t -> "PAYMENT_FOLLOWUP".equals(t.type()))
                .findFirst()
                .orElseThrow();
        assertThat(followupTask.amount()).isEqualTo(500);
        assertThat(followupTask.title()).isEqualTo("Collect ₹500 from Rahul");

        verify(assistantActionRepo).save(pendingAction);
    }

    @Test
    @DisplayName("PATCH: INSUFFICIENT_STOCK throws 409 and keeps previous proposal unchanged")
    void testPatchInsufficientStockThrowsAndKeepsPreviousProposal() {
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));
        rice.setCurrentStock(3);
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));

        PatchActionRequestDto patchRequest = new PatchActionRequestDto(
                new PatchActionRequestDto.PatchProposal(
                        new PatchActionRequestDto.PatchCustomer("cust-rahul", "Rahul", false),
                        List.of(new PatchActionRequestDto.PatchItem("prod-rice", "Rice bag (25kg)", 4, 500, 2000)),
                        null,
                        1500,
                        "CASH",
                        null,
                        null,
                        List.of()
                )
        );

        assertThatThrownBy(() -> assistantService.patchAction("act-456", patchRequest))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Only 3 Rice bag (25kg) in stock");

        // Action must not have been updated in repository
        verify(assistantActionRepo, never()).save(any(AssistantAction.class));
        assertThat(pendingAction.getStatus()).isEqualTo("PENDING_CONFIRMATION");
    }

    @Test
    @DisplayName("PATCH: non-pending action throws ACTION_NOT_PENDING")
    void testPatchNonPendingActionThrows() {
        pendingAction.setStatus("EXECUTED");
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));

        PatchActionRequestDto patchRequest = new PatchActionRequestDto(
                new PatchActionRequestDto.PatchProposal(null, List.of(), null, 0, null, null, null, List.of())
        );

        assertThatThrownBy(() -> assistantService.patchAction("act-456", patchRequest))
                .isInstanceOf(ActionNotPendingException.class);
    }

    @Test
    @DisplayName("CANCEL: PENDING action sets CANCELLED and returns 200")
    void testCancelPendingAction() {
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));

        CancelResultDto result = assistantService.cancelAction("act-456");

        assertThat(result.actionId()).isEqualTo("act-456");
        assertThat(result.status()).isEqualTo("CANCELLED");
        assertThat(pendingAction.getStatus()).isEqualTo("CANCELLED");
        verify(assistantActionRepo).save(pendingAction);
    }

    @Test
    @DisplayName("CANCEL: already CANCELLED action returns same 200 without duplicate save")
    void testCancelAlreadyCancelledAction() {
        pendingAction.setStatus("CANCELLED");
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));

        CancelResultDto result = assistantService.cancelAction("act-456");

        assertThat(result.actionId()).isEqualTo("act-456");
        assertThat(result.status()).isEqualTo("CANCELLED");
        verify(assistantActionRepo, never()).save(pendingAction);
    }

    @Test
    @DisplayName("CANCEL: EXECUTED action throws ACTION_NOT_PENDING (409)")
    void testCancelExecutedActionThrows() {
        pendingAction.setStatus("EXECUTED");
        when(assistantActionRepo.findById("act-456")).thenReturn(Optional.of(pendingAction));

        assertThatThrownBy(() -> assistantService.cancelAction("act-456"))
                .isInstanceOf(ActionNotPendingException.class);
    }
}
