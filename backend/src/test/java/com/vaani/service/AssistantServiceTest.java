package com.vaani.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmExtraction;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.dto.AssistantRequest;
import com.vaani.dto.AssistantResponse;
import com.vaani.dto.PaymentProposalDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.dto.WarningDto;
import com.vaani.entity.AssistantAction;
import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Product;
import com.vaani.entity.Task;
import com.vaani.repository.AssistantActionRepository;
import com.vaani.repository.CustomerRepository;
import com.vaani.repository.ProductRepository;
import com.vaani.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantServiceTest {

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
    private com.vaani.repository.SaleRepository saleRepo;

    @Mock
    private com.vaani.repository.SaleItemRepository saleItemRepo;

    @Mock
    private com.vaani.repository.PaymentRepository paymentRepo;

    @Mock
    private com.vaani.repository.StockMovementRepository stockMovementRepo;

    @Mock
    private com.vaani.repository.AuditLogRepository auditLogRepo;

    @Mock
    private CustomerService customerService;

    private NameResolver nameResolver;
    private Clock clock;
    private ObjectMapper objectMapper;
    private AssistantService assistantService;

    private Business business;
    private Customer rahul;
    private Product rice;

    @BeforeEach
    void setUp() {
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
        business.setId("biz-1");
        business.setName("Kirana Store");

        rahul = new Customer();
        rahul.setId("cust-rahul");
        rahul.setBusiness(business);
        rahul.setName("Rahul");
        rahul.setPhone("+919876543210");

        rice = new Product();
        rice.setId("prod-rice");
        rice.setBusiness(business);
        rice.setName("Rice bag (25kg)");
        rice.setUnit("bag");
        rice.setPrice(500);
        rice.setCurrentStock(20);
        rice.setLowStockThreshold(5);
        rice.setAliases("chawal,rice");
    }

    @Test
    void testRahulSaleProposalExactMatch() {
        String message = "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana";
        AssistantRequest request = new AssistantRequest("conv-1", message, null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_SALE");
        extraction.setCustomerName("Rahul");

        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("Rice bag (25kg)");
        item.setQuantity(5.0);
        extraction.setItems(List.of(item));

        extraction.setTotalAmount(2500);
        extraction.setPaidAmount(1500);
        extraction.setPaymentMethod("CASH");

        LlmExtraction.LlmTask supplierTask = new LlmExtraction.LlmTask();
        supplierTask.setType("SUPPLIER_CALL");
        supplierTask.setTitle("Supplier ko call");
        supplierTask.setDueAt("2026-11-29T09:00:00+05:30");
        extraction.setTasks(List.of(supplierTask));

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahul));
        when(productRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rice));
        when(llmService.extract(eq("conv-1"), eq(message), eq("none"), eq("biz-1"))).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.conversationId()).isEqualTo("conv-1");
        assertThat(response.kind()).isEqualTo("PROPOSAL");
        assertThat(response.reply()).isEqualTo("Sold 5 rice bags to Rahul for ₹2,500, ₹1,500 paid. Confirm?");

        assertThat(response.action()).isNotNull();
        assertThat(response.action().status()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(response.action().intent()).isEqualTo("RECORD_SALE");
        assertThat(response.action().warnings()).isEmpty();

        SaleProposalDto proposal = (SaleProposalDto) response.action().proposal();
        assertThat(proposal.customer().id()).isEqualTo("cust-rahul");
        assertThat(proposal.customer().name()).isEqualTo("Rahul");
        assertThat(proposal.customer().isNew()).isFalse();

        assertThat(proposal.items()).hasSize(1);
        assertThat(proposal.items().get(0).productId()).isEqualTo("prod-rice");
        assertThat(proposal.items().get(0).productName()).isEqualTo("Rice bag (25kg)");
        assertThat(proposal.items().get(0).quantity()).isEqualTo(5);
        assertThat(proposal.items().get(0).unitPrice()).isEqualTo(500);
        assertThat(proposal.items().get(0).lineTotal()).isEqualTo(2500);

        assertThat(proposal.totalAmount()).isEqualTo(2500);
        assertThat(proposal.paidAmount()).isEqualTo(1500);
        assertThat(proposal.paymentMethod()).isEqualTo("CASH");
        assertThat(proposal.balanceAmount()).isEqualTo(1000);

        assertThat(proposal.tasks()).hasSize(2);
        assertThat(proposal.tasks().get(0).type()).isEqualTo("SUPPLIER_CALL");
        assertThat(proposal.tasks().get(0).title()).isEqualTo("Call supplier");
        assertThat(proposal.tasks().get(0).dueAt()).isEqualTo("2026-11-29T09:00:00+05:30");

        assertThat(proposal.tasks().get(1).type()).isEqualTo("PAYMENT_FOLLOWUP");
        assertThat(proposal.tasks().get(1).title()).isEqualTo("Collect ₹1,000 from Rahul");
        assertThat(proposal.tasks().get(1).customerId()).isEqualTo("cust-rahul");
        assertThat(proposal.tasks().get(1).amount()).isEqualTo(1000);
        assertThat(proposal.tasks().get(1).dueAt()).isEqualTo("2026-11-29T10:00:00+05:30");

        ArgumentCaptor<AssistantAction> actionCaptor = ArgumentCaptor.forClass(AssistantAction.class);
        verify(assistantActionRepo).save(actionCaptor.capture());
        AssistantAction saved = actionCaptor.getValue();
        assertThat(saved.getStatus()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(saved.getIntent()).isEqualTo("RECORD_SALE");
        assertThat(saved.getConversationId()).isEqualTo("conv-1");
    }

    @Test
    void testQueryBalanceReturnsAnswerFromDb() {
        AssistantRequest request = new AssistantRequest("conv-1", "Rahul ka kitna baaki hai?", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("QUERY_BALANCE");
        extraction.setCustomerName("Rahul");

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahul));
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("ANSWER");
        assertThat(response.reply()).isEqualTo("Rahul owes ₹1,000.");
        assertThat(response.action()).isNull();

        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testQueryStockReturnsAnswerFromDb() {
        AssistantRequest request = new AssistantRequest("conv-1", "kitna rice bacha hai", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("QUERY_STOCK");
        extraction.setProductName("rice");

        when(productRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rice));
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("ANSWER");
        assertThat(response.reply()).isEqualTo("Rice bag (25kg) has 20 in stock.");
        assertThat(response.action()).isNull();

        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testReplyingToDueTaskWithTaskIdReturnsPaymentProposal() {
        Task task8 = new Task(
                "task-8",
                business,
                "PAYMENT_FOLLOWUP",
                "Collect ₹1,000 from Rahul",
                OffsetDateTime.parse("2026-11-28T10:00:00+05:30"),
                "PENDING",
                rahul,
                1000,
                "Did Rahul pay ₹1,000?",
                null
        );

        AssistantRequest request = new AssistantRequest("conv-1", "haan, UPI se de diya", "task-8");

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_PAYMENT");
        extraction.setCustomerName("Rahul");
        extraction.setPaymentMethod("UPI");
        // paidAmount omitted by LLM, defaults to task amount

        when(taskRepo.findById("task-8")).thenReturn(Optional.of(task8));
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);
        when(llmService.extract(eq("conv-1"), eq("haan, UPI se de diya"), eq("Customer: Rahul, Amount: ₹1000"), eq("biz-1")))
                .thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("PROPOSAL");
        assertThat(response.reply()).isEqualTo("Record ₹1,000 UPI payment from Rahul? His balance will be ₹0.");
        assertThat(response.action()).isNotNull();
        assertThat(response.action().intent()).isEqualTo("RECORD_PAYMENT");
        assertThat(response.action().status()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(response.action().warnings()).isEmpty();

        PaymentProposalDto proposal = (PaymentProposalDto) response.action().proposal();
        assertThat(proposal.customer().id()).isEqualTo("cust-rahul");
        assertThat(proposal.customer().name()).isEqualTo("Rahul");
        assertThat(proposal.amount()).isEqualTo(1000);
        assertThat(proposal.method()).isEqualTo("UPI");
        assertThat(proposal.balanceAfter()).isEqualTo(0);
        assertThat(proposal.settlesTaskId()).isEqualTo("task-8");

        verify(assistantActionRepo).save(any(AssistantAction.class));
    }

    @Test
    void testPaymentProposalWithPartialPaymentWarning() {
        Task task8 = new Task(
                "task-8",
                business,
                "PAYMENT_FOLLOWUP",
                "Collect ₹1,000 from Rahul",
                OffsetDateTime.parse("2026-11-28T10:00:00+05:30"),
                "PENDING",
                rahul,
                1000,
                "Did Rahul pay ₹1,000?",
                null
        );

        AssistantRequest request = new AssistantRequest("conv-1", "500 cash diya", "task-8");

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_PAYMENT");
        extraction.setCustomerName("Rahul");
        extraction.setPaidAmount(500);
        extraction.setPaymentMethod("CASH");

        when(taskRepo.findById("task-8")).thenReturn(Optional.of(task8));
        when(customerService.computeBalance("cust-rahul")).thenReturn(1000L);
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("PROPOSAL");
        assertThat(response.action().warnings()).hasSize(1);
        assertThat(response.action().warnings().get(0).code()).isEqualTo("PARTIAL_PAYMENT");

        PaymentProposalDto proposal = (PaymentProposalDto) response.action().proposal();
        assertThat(proposal.amount()).isEqualTo(500);
        assertThat(proposal.balanceAfter()).isEqualTo(500);
    }

    @Test
    void testUnknownIntentReturnsStandardAnswer() {
        AssistantRequest request = new AssistantRequest("conv-1", "kya haal hai", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("UNKNOWN");

        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("ANSWER");
        assertThat(response.reply()).isEqualTo("I didn't understand that. Try a sale, a payment or a question.");
        assertThat(response.action()).isNull();

        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testProductNotFoundReturnsClarification() {
        AssistantRequest request = new AssistantRequest("conv-1", "5 cheeni becha", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_SALE");
        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("cheeni");
        item.setQuantity(5.0);
        extraction.setItems(List.of(item));

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahul));
        when(productRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rice));
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("CLARIFICATION");
        assertThat(response.reply()).isEqualTo("I couldn't find 'cheeni' in your products.");
        assertThat(response.action()).isNull();
        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testInsufficientStockReturnsClarification() {
        AssistantRequest request = new AssistantRequest("conv-1", "Rahul ko 25 rice bag becha", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_SALE");
        extraction.setCustomerName("Rahul");
        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("Rice bag (25kg)");
        item.setQuantity(25.0);
        extraction.setItems(List.of(item));

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahul));
        when(productRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rice));
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("CLARIFICATION");
        assertThat(response.reply()).isEqualTo("Only 20 Rice bag (25kg) in stock. Sell 20 instead?");
        assertThat(response.action()).isNull();
        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testMultipleCustomersReturnsClarification() {
        Customer rahulSharma = new Customer();
        rahulSharma.setId("cust-1");
        rahulSharma.setBusiness(business);
        rahulSharma.setName("Rahul Sharma");

        Customer rahulVerma = new Customer();
        rahulVerma.setId("cust-2");
        rahulVerma.setBusiness(business);
        rahulVerma.setName("Rahul Verma");

        AssistantRequest request = new AssistantRequest("conv-1", "Rahul ko 1 rice becha", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_SALE");
        extraction.setCustomerName("Rahul");
        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("Rice bag (25kg)");
        item.setQuantity(1.0);
        extraction.setItems(List.of(item));

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahulSharma, rahulVerma));
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("CLARIFICATION");
        assertThat(response.reply()).isEqualTo("Which Rahul: Rahul Sharma or Rahul Verma?");
        assertThat(response.action()).isNull();
        verify(assistantActionRepo, never()).save(any());
    }

    @Test
    void testNewCustomerAndPriceMismatchAndMethodAssumedWarnings() {
        AssistantRequest request = new AssistantRequest("conv-1", "Sanjay ko 1 rice bag becha 600 mein, 200 diya", null);

        LlmExtraction extraction = new LlmExtraction();
        extraction.setIntent("RECORD_SALE");
        extraction.setCustomerName("Sanjay");
        LlmExtraction.LlmItem item = new LlmExtraction.LlmItem();
        item.setProductName("Rice bag (25kg)");
        item.setQuantity(1.0);
        extraction.setItems(List.of(item));
        extraction.setTotalAmount(600);
        extraction.setPaidAmount(200);

        when(customerRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rahul));
        when(productRepo.findAllByBusinessIdOrderByNameAsc("biz-1")).thenReturn(List.of(rice));
        when(llmService.extract(any(), any(), any(), any())).thenReturn(extraction);

        AssistantResponse response = assistantService.processCommand(request);

        assertThat(response.kind()).isEqualTo("PROPOSAL");
        SaleProposalDto proposal = (SaleProposalDto) response.action().proposal();
        assertThat(proposal.customer().id()).isNull();
        assertThat(proposal.customer().name()).isEqualTo("Sanjay");
        assertThat(proposal.customer().isNew()).isTrue();
        assertThat(proposal.paymentMethod()).isEqualTo("CASH");

        List<String> warningCodes = response.action().warnings().stream().map(WarningDto::code).toList();
        assertThat(warningCodes).contains("NEW_CUSTOMER", "PRICE_MISMATCH", "METHOD_ASSUMED");
    }
}
