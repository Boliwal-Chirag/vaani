package com.vaani.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmExtraction;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.SeedConfig;
import com.vaani.dto.AssistantRequest;
import com.vaani.dto.AssistantResponse;
import com.vaani.dto.ConfirmResultDto;
import com.vaani.dto.PaymentProposalDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.entity.AssistantAction;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Payment;
import com.vaani.entity.Product;
import com.vaani.entity.Sale;
import com.vaani.entity.SaleItem;
import com.vaani.entity.StockMovement;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemoFlowEndToEndTest {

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

    private final Map<String, AssistantAction> actionDb = new HashMap<>();

    @BeforeEach
    void setUp() {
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
    }

    @Test
    @DisplayName("End-to-End Demo Path: Rahul sale sentence -> Confirm (balance 1000) -> Due Task reply 'haan, UPI se de diya' -> Confirm Payment (balance 0, task DONE)")
    void testEndToEndDemoPath() throws Exception {
        // ── Step 1: The Rahul sentence ──────────────────────────────────────────
        String rahulSentence = "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana";

        LlmExtraction extractionSale = new LlmExtraction();
        extractionSale.setIntent("RECORD_SALE");
        extractionSale.setCustomerName("Rahul");
        extractionSale.setProductName("rice bag");
        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("rice bag");
        item.setQuantity(5.0);
        extractionSale.setItems(List.of(item));
        extractionSale.setTotalAmount(2500);
        extractionSale.setPaidAmount(1500);
        extractionSale.setPaymentMethod("cash");
        LlmExtraction.LlmTask taskExt = new LlmExtraction.LlmTask();
        taskExt.setType("SUPPLIER_CALL");
        taskExt.setTitle("supplier ko call");
        taskExt.setDueAt("2026-11-28T09:00:00+05:30");
        extractionSale.setTasks(List.of(taskExt));

        when(customerRepo.findAllByBusinessIdOrderByNameAsc(SeedConfig.BIZ_ID)).thenReturn(List.of(rahul));
        when(productRepo.findAllByBusinessIdOrderByNameAsc(SeedConfig.BIZ_ID)).thenReturn(List.of(rice));
        when(productRepo.findById("prod-rice")).thenReturn(Optional.of(rice));
        when(llmService.extract(eq("conv-1"), eq(rahulSentence), eq("none"), eq(SeedConfig.BIZ_ID))).thenReturn(extractionSale);

        // Capture saved actions in our actionDb mock
        when(assistantActionRepo.save(any(AssistantAction.class))).thenAnswer(inv -> {
            AssistantAction a = inv.getArgument(0);
            actionDb.put(a.getId(), a);
            return a;
        });

        AssistantResponse saleResponse = assistantService.processCommand(new AssistantRequest("conv-1", rahulSentence, null));

        assertThat(saleResponse.kind()).isEqualTo("PROPOSAL");
        assertThat(saleResponse.action()).isNotNull();
        String saleActionId = saleResponse.action().actionId();
        assertThat(saleActionId).startsWith("act-");

        SaleProposalDto saleProposal = (SaleProposalDto) saleResponse.action().proposal();
        assertThat(saleProposal.customer().id()).isEqualTo("cust-rahul");
        assertThat(saleProposal.totalAmount()).isEqualTo(2500);
        assertThat(saleProposal.paidAmount()).isEqualTo(1500);
        assertThat(saleProposal.balanceAmount()).isEqualTo(1000);
        assertThat(saleProposal.tasks()).hasSize(2);

        // ── Step 2: Confirm the Sale ─────────────────────────────────────────────
        when(assistantActionRepo.findByIdForUpdate(saleActionId)).thenAnswer(inv -> Optional.ofNullable(actionDb.get(saleActionId)));
        when(productRepo.existsById("prod-rice")).thenReturn(true);
        when(customerRepo.findById("cust-rahul")).thenReturn(Optional.of(rahul));
        when(productRepo.deductStock("prod-rice", 5)).thenReturn(1);
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);

        ConfirmResultDto saleConfirm = assistantService.confirmAction(saleActionId);

        assertThat(saleConfirm.status()).isEqualTo("EXECUTED");
        assertThat(saleConfirm.result().saleId()).isNotNull();
        assertThat(saleConfirm.result().paymentId()).isNotNull();
        assertThat(saleConfirm.result().customerBalance()).isEqualTo(1000);
        assertThat(saleConfirm.message()).contains("Rahul owes ₹1,000.");
        assertThat(saleConfirm.result().taskIds()).hasSize(2);

        // Find the payment followup task ID
        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepo, org.mockito.Mockito.atLeast(2)).save(taskCaptor.capture());
        Task followupTask = taskCaptor.getAllValues().stream()
                .filter(t -> "PAYMENT_FOLLOWUP".equals(t.getType()))
                .findFirst()
                .orElseThrow();
        String followupTaskId = followupTask.getId();

        // ── Step 3: GET /tasks/due -> Reply with taskId "haan, UPI se de diya" ──
        // (advance-day simulated by using the due followupTask)
        when(taskRepo.findById(followupTaskId)).thenReturn(Optional.of(followupTask));

        LlmExtraction extractionPayment = new LlmExtraction();
        extractionPayment.setIntent("RECORD_PAYMENT");
        extractionPayment.setCustomerName("Rahul");
        extractionPayment.setPaymentMethod("UPI");
        // paidAmount omitted, should default to task amount (1000)

        when(llmService.extract(eq("conv-1"), eq("haan, UPI se de diya"), eq("Customer: Rahul, Amount: ₹1000"), eq(SeedConfig.BIZ_ID)))
                .thenReturn(extractionPayment);

        AssistantResponse paymentResponse = assistantService.processCommand(new AssistantRequest("conv-1", "haan, UPI se de diya", followupTaskId));

        assertThat(paymentResponse.kind()).isEqualTo("PROPOSAL");
        assertThat(paymentResponse.action()).isNotNull();
        assertThat(paymentResponse.action().intent()).isEqualTo("RECORD_PAYMENT");
        String paymentActionId = paymentResponse.action().actionId();

        PaymentProposalDto paymentProposal = (PaymentProposalDto) paymentResponse.action().proposal();
        assertThat(paymentProposal.customer().id()).isEqualTo("cust-rahul");
        assertThat(paymentProposal.amount()).isEqualTo(1000);
        assertThat(paymentProposal.method()).isEqualTo("UPI");
        assertThat(paymentProposal.balanceAfter()).isEqualTo(0);
        assertThat(paymentProposal.settlesTaskId()).isEqualTo(followupTaskId);

        // ── Step 4: Confirm the Payment ──────────────────────────────────────────
        when(assistantActionRepo.findByIdForUpdate(paymentActionId)).thenAnswer(inv -> Optional.ofNullable(actionDb.get(paymentActionId)));
        // Balance after 1000 payment drops to 0
        when(customerService.computeBalance("cust-rahul")).thenReturn(0L);

        ConfirmResultDto paymentConfirm = assistantService.confirmAction(paymentActionId);

        assertThat(paymentConfirm.status()).isEqualTo("EXECUTED");
        assertThat(paymentConfirm.result().paymentId()).isNotNull();
        assertThat(paymentConfirm.result().saleId()).isNull();
        assertThat(paymentConfirm.result().customerBalance()).isEqualTo(0);
        assertThat(paymentConfirm.message()).isEqualTo("Payment of ₹1,000 recorded. Rahul's balance is ₹0.");

        // The settled task is now DONE
        assertThat(followupTask.getStatus()).isEqualTo("DONE");
    }
}
