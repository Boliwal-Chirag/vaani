package com.vaani.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.SeedConfig;
import com.vaani.dto.ConfirmResultDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.dto.TaskProposalDto;
import com.vaani.entity.AssistantAction;
import com.vaani.entity.AuditLog;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Payment;
import com.vaani.entity.Product;
import com.vaani.entity.Sale;
import com.vaani.entity.SaleItem;
import com.vaani.entity.StockMovement;
import com.vaani.entity.Task;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfirmSaleIntegrationTest {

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
    private SaleProposalDto rahulProposal;
    private AssistantAction pendingAction;

    @BeforeEach
    void setUp() throws Exception {
        nameResolver = new NameResolver();
        clock = Clock.fixed(Instant.parse("2026-11-28T04:30:00Z"), ClockConfig.ZONE_KOLKATA);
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
        rice.setCurrentStock(40); // Initial stock 40
        rice.setLowStockThreshold(5);

        // Build proposal for Rahul's sale: 5 rice bags for 2500, 1500 paid, balance 1000
        SaleProposalDto.CustomerRef customerRef = new SaleProposalDto.CustomerRef("cust-rahul", "Rahul", false);
        SaleProposalDto.ItemRef itemRef = new SaleProposalDto.ItemRef("prod-rice", "Rice bag (25kg)", 5, 500, 2500);
        TaskProposalDto task1 = new TaskProposalDto("SUPPLIER_CALL", "Call supplier", "2026-11-29T09:00:00+05:30", null, null);
        TaskProposalDto task2 = new TaskProposalDto("PAYMENT_FOLLOWUP", "Collect ₹1,000 from Rahul", "2026-11-29T10:00:00+05:30", "cust-rahul", 1000);

        rahulProposal = new SaleProposalDto(
                customerRef,
                List.of(itemRef),
                2500,
                1500,
                "CASH",
                1000,
                List.of(task1, task2)
        );

        pendingAction = new AssistantAction(
                "act-456",
                "conv-1",
                "RECORD_SALE",
                objectMapper.writeValueAsString(rahulProposal),
                "PENDING_CONFIRMATION",
                null,
                OffsetDateTime.now(clock)
        );
    }

    @Test
    @DisplayName("(a) Rahul sale confirm creates exactly 1 sale, 1 payment, 2 tasks, stock 40 -> 35, and balance 1000")
    void testRahulSaleConfirmCreatesExpectedRowsAndDeductsStock() {
        // Arrange
        when(assistantActionRepo.findByIdForUpdate("act-456")).thenReturn(Optional.of(pendingAction));
        when(productRepo.existsById("prod-rice")).thenReturn(true);
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));
        when(productRepo.deductStock("prod-rice", 5)).thenAnswer(invocation -> {
            rice.setCurrentStock(rice.getCurrentStock() - 5); // 40 -> 35
            return 1;
        });
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);

        // Act
        ConfirmResultDto result = assistantService.confirmAction("act-456");

        // Assert
        assertThat(result.actionId()).isEqualTo("act-456");
        assertThat(result.status()).isEqualTo("EXECUTED");
        assertThat(result.message()).isEqualTo("Sale recorded. Rahul owes ₹1,000.");

        assertThat(result.result().saleId()).isNotNull();
        assertThat(result.result().paymentId()).isNotNull();
        assertThat(result.result().customerBalance()).isEqualTo(1000);
        assertThat(result.result().taskIds()).hasSize(2);

        // Stock 40 -> 35
        assertThat(rice.getCurrentStock()).isEqualTo(35);
        verify(productRepo, times(1)).deductStock("prod-rice", 5);

        // Exactly 1 sale, 1 payment, 2 tasks, 1 stock_movement, 1 audit_log
        verify(saleRepo, times(1)).save(any(Sale.class));
        verify(saleItemRepo, times(1)).save(any(SaleItem.class));
        verify(paymentRepo, times(1)).save(any(Payment.class));
        verify(taskRepo, times(2)).save(any(Task.class));
        verify(stockMovementRepo, times(1)).save(any(StockMovement.class));
        verify(auditLogRepo, times(1)).save(any(AuditLog.class));

        // Action updated to EXECUTED
        assertThat(pendingAction.getStatus()).isEqualTo("EXECUTED");
        assertThat(pendingAction.getResultJson()).isNotNull();
        verify(assistantActionRepo, times(1)).save(pendingAction);
    }

    @Test
    @DisplayName("(b) A second confirm returns the same result and adds no rows")
    void testSecondConfirmIsIdempotentAndAddsNoRows() {
        // Arrange: first confirm executes
        when(assistantActionRepo.findByIdForUpdate("act-456")).thenReturn(Optional.of(pendingAction));
        when(productRepo.existsById("prod-rice")).thenReturn(true);
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));
        when(productRepo.deductStock("prod-rice", 5)).thenReturn(1);
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);

        ConfirmResultDto firstResult = assistantService.confirmAction("act-456");

        // Reset invocation counters
        // Now pendingAction has status EXECUTED and resultJson stored
        assertThat(pendingAction.getStatus()).isEqualTo("EXECUTED");
        assertThat(pendingAction.getResultJson()).isNotNull();

        // Act: second confirm
        ConfirmResultDto secondResult = assistantService.confirmAction("act-456");

        // Assert
        assertThat(secondResult.actionId()).isEqualTo(firstResult.actionId());
        assertThat(secondResult.status()).isEqualTo("EXECUTED");
        assertThat(secondResult.message()).isEqualTo(firstResult.message());
        assertThat(secondResult.result().saleId()).isEqualTo(firstResult.result().saleId());
        assertThat(secondResult.result().paymentId()).isEqualTo(firstResult.result().paymentId());
        assertThat(secondResult.result().customerBalance()).isEqualTo(firstResult.result().customerBalance());
        assertThat(secondResult.result().taskIds()).isEqualTo(firstResult.result().taskIds());

        // Verifying that after the second call, no additional rows were created:
        // Still exactly 1 sale, 1 payment, 2 tasks total across both calls
        verify(saleRepo, times(1)).save(any(Sale.class));
        verify(paymentRepo, times(1)).save(any(Payment.class));
        verify(taskRepo, times(2)).save(any(Task.class));
        verify(productRepo, times(1)).deductStock("prod-rice", 5);
        verify(stockMovementRepo, times(1)).save(any(StockMovement.class));
        verify(auditLogRepo, times(1)).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("(c) Stock set to 3 beforehand -> INSUFFICIENT_STOCK and zero rows written")
    void testInsufficientStockThrowsAndWritesZeroRows() {
        // Arrange: stock set to 3 beforehand
        rice.setCurrentStock(3);
        when(assistantActionRepo.findByIdForUpdate("act-456")).thenReturn(Optional.of(pendingAction));
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));
        when(productRepo.existsById("prod-rice")).thenReturn(true);
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        // deductStock fails because stock 3 < 5
        when(productRepo.deductStock("prod-rice", 5)).thenReturn(0);

        // Act & Assert
        assertThatThrownBy(() -> assistantService.confirmAction("act-456"))
                .isInstanceOf(InsufficientStockException.class);

        // Action must stay PENDING_CONFIRMATION
        assertThat(pendingAction.getStatus()).isEqualTo("PENDING_CONFIRMATION");

        // Zero rows written
        verify(stockMovementRepo, never()).save(any(StockMovement.class));
        verify(auditLogRepo, never()).save(any(AuditLog.class));
    }
}
