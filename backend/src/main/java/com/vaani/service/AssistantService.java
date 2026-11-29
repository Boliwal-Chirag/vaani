package com.vaani.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaani.ai.LlmExtraction;
import com.vaani.ai.LlmService;
import com.vaani.config.ClockConfig;
import com.vaani.config.SeedConfig;
import com.vaani.config.TenantContext;
import com.vaani.dto.AssistantRequest;
import com.vaani.dto.AssistantResponse;
import com.vaani.dto.CancelResultDto;
import com.vaani.dto.ConfirmResultDto;
import com.vaani.dto.PatchActionRequestDto;
import com.vaani.dto.PaymentProposalDto;
import com.vaani.dto.ProposedActionDto;
import com.vaani.dto.SaleProposalDto;
import com.vaani.dto.TaskProposalDto;
import com.vaani.dto.WarningDto;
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
import com.vaani.exception.ResourceNotFoundException;
import com.vaani.exception.ValidationException;
import com.vaani.repository.AssistantActionRepository;
import com.vaani.repository.AuditLogRepository;
import com.vaani.repository.CustomerRepository;
import com.vaani.repository.PaymentRepository;
import com.vaani.repository.ProductRepository;
import com.vaani.repository.SaleItemRepository;
import com.vaani.repository.SaleRepository;
import com.vaani.repository.StockMovementRepository;
import com.vaani.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final LlmService llmService;
    private final NameResolver nameResolver;
    private final CustomerRepository customerRepo;
    private final ProductRepository productRepo;
    private final TaskRepository taskRepo;
    private final AssistantActionRepository assistantActionRepo;
    private final SaleRepository saleRepo;
    private final SaleItemRepository saleItemRepo;
    private final PaymentRepository paymentRepo;
    private final StockMovementRepository stockMovementRepo;
    private final AuditLogRepository auditLogRepo;
    private final CustomerService customerService;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    private final AtomicLong conversationCounter = new AtomicLong(0);

    public AssistantService(LlmService llmService,
                            NameResolver nameResolver,
                            CustomerRepository customerRepo,
                            ProductRepository productRepo,
                            TaskRepository taskRepo,
                            AssistantActionRepository assistantActionRepo,
                            SaleRepository saleRepo,
                            SaleItemRepository saleItemRepo,
                            PaymentRepository paymentRepo,
                            StockMovementRepository stockMovementRepo,
                            AuditLogRepository auditLogRepo,
                            CustomerService customerService,
                            Clock clock,
                            ObjectMapper objectMapper) {
        this.llmService = llmService;
        this.nameResolver = nameResolver;
        this.customerRepo = customerRepo;
        this.productRepo = productRepo;
        this.taskRepo = taskRepo;
        this.assistantActionRepo = assistantActionRepo;
        this.saleRepo = saleRepo;
        this.saleItemRepo = saleItemRepo;
        this.paymentRepo = paymentRepo;
        this.stockMovementRepo = stockMovementRepo;
        this.auditLogRepo = auditLogRepo;
        this.customerService = customerService;
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    public AssistantResponse processCommand(AssistantRequest request) {
        String conversationId = (request.conversationId() != null && !request.conversationId().isBlank())
                ? request.conversationId()
                : "conv-" + conversationCounter.incrementAndGet();

        // 1. Resolve task context if taskId is provided
        Task linkedTask = null;
        String taskContext = "none";
        if (request.taskId() != null && !request.taskId().isBlank()) {
            linkedTask = taskRepo.findOwnedByIdWithCustomer(request.taskId())
                    .or(() -> taskRepo.findOwnedById(request.taskId()))
                    .orElse(null);
            if (linkedTask != null) {
                String custName = "Customer";
                if (linkedTask.getCustomer() != null) {
                    try {
                        custName = linkedTask.getCustomer().getName();
                    } catch (Exception e) {
                        custName = customerRepo.findOwnedById(linkedTask.getCustomer().getId())
                                .map(Customer::getName)
                                .orElse("Customer");
                    }
                }
                int amt = linkedTask.getAmount() != null ? linkedTask.getAmount() : 0;
                taskContext = "Customer: " + custName + ", Amount: ₹" + amt;
            }
        }

        // 2. Extract structured data from LLM
        LlmExtraction extraction = llmService.extract(
                conversationKey(conversationId),
                request.message(),
                taskContext,
                TenantContext.businessId()
        );

        String intent = extraction.getIntent() != null ? extraction.getIntent().toUpperCase() : "UNKNOWN";

        // If taskId was passed and user message is affirmative or payment, ensure intent is RECORD_PAYMENT
        if (linkedTask != null && ("UNKNOWN".equals(intent) || intent.isBlank())) {
            intent = "RECORD_PAYMENT";
        }

        return switch (intent) {
            case "RECORD_SALE" -> handleRecordSale(conversationId, request.message(), extraction);
            case "RECORD_PAYMENT" -> handleRecordPayment(conversationId, request.message(), extraction, linkedTask);
            case "CREATE_TASK" -> handleCreateTask(conversationId, request.message(), extraction);
            case "QUERY_BALANCE" -> handleQueryBalance(conversationId, request.message(), extraction);
            case "QUERY_STOCK" -> handleQueryStock(conversationId, request.message(), extraction);
            case "UNKNOWN" -> handleUnknown(conversationId, request.message());
            default -> handleUnknown(conversationId, request.message());
        };
    }

    @Transactional
    public ConfirmResultDto confirmAction(String actionId) {
        // 1. Load assistant_actions row with pessimistic write lock (SELECT ... FOR UPDATE)
        AssistantAction action = assistantActionRepo.findOwnedForUpdate(actionId)
                .orElseThrow(() -> new ResourceNotFoundException("Action not found: " + actionId));

        if ("EXECUTED".equals(action.getStatus())) {
            try {
                return objectMapper.readValue(action.getResultJson(), ConfirmResultDto.class);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to parse cached result_json", e);
            }
        }

        if ("CANCELLED".equals(action.getStatus())) {
            throw new ActionNotPendingException("Action " + actionId + " has been cancelled");
        }

        if (!"PENDING_CONFIRMATION".equals(action.getStatus())) {
            throw new ActionNotPendingException("Action " + actionId + " is not pending confirmation");
        }

        return switch (action.getIntent()) {
            case "RECORD_SALE" -> executeConfirmSale(action);
            case "RECORD_PAYMENT" -> executeConfirmPayment(action);
            case "CREATE_TASK" -> executeConfirmCreateTask(action);
            default -> throw new ValidationException("Unsupported intent for confirmation: " + action.getIntent());
        };
    }

    private ConfirmResultDto executeConfirmSale(AssistantAction action) {
        String actionId = action.getId();

        // 2. Re-validate stored proposal
        SaleProposalDto proposal;
        try {
            proposal = objectMapper.readValue(action.getProposalJson(), SaleProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new ValidationException("Corrupted proposal JSON for action: " + actionId);
        }

        Business business = new Business();
        business.setId(TenantContext.businessId());

        for (SaleProposalDto.ItemRef item : proposal.items()) {
            if (productRepo.findOwnedById(item.productId()).isEmpty()) {
                throw new ValidationException("Product not found: " + item.productId());
            }
        }

        // 3. Create or resolve customer
        Customer customer;
        if (proposal.customer().isNew() || proposal.customer().id() == null) {
            String newCustomerId = "cust-" + UUID.randomUUID().toString().substring(0, 8);
            customer = new Customer();
            customer.setId(newCustomerId);
            customer.setBusiness(business);
            customer.setName(proposal.customer().name());
            customerRepo.save(customer);
        } else {
            customer = customerRepo.findOwnedById(proposal.customer().id())
                    .orElseThrow(() -> new ValidationException("Customer not found: " + proposal.customer().id()));
        }

        OffsetDateTime now = OffsetDateTime.now(clock).atZoneSameInstant(ClockConfig.ZONE_KOLKATA).toOffsetDateTime();

        // 4. Insert sale and sale_items
        String saleId = "sale-" + UUID.randomUUID().toString().substring(0, 8);
        Sale sale = new Sale(saleId, business, customer, proposal.totalAmount(), now, action.getId());
        saleRepo.save(sale);

        for (SaleProposalDto.ItemRef item : proposal.items()) {
            String saleItemId = "item-" + UUID.randomUUID().toString().substring(0, 8);
            Product product = productRepo.findOwnedById(item.productId()).orElseThrow();
            SaleItem saleItem = new SaleItem(saleItemId, sale, product, item.quantity(), item.unitPrice());
            saleItemRepo.save(saleItem);
        }

        // 5. If paidAmount > 0, insert payment linked to sale
        String paymentId = null;
        if (proposal.paidAmount() > 0) {
            paymentId = "pay-" + UUID.randomUUID().toString().substring(0, 8);
            String method = (proposal.paymentMethod() != null && !proposal.paymentMethod().isBlank())
                    ? proposal.paymentMethod()
                    : "CASH";
            Payment payment = new Payment(paymentId, business, customer, sale, proposal.paidAmount(), method, now, action.getId());
            paymentRepo.save(payment);
        }

        // 6. Deduct stock per item with conditional update
        for (SaleProposalDto.ItemRef item : proposal.items()) {
            int updated = productRepo.deductStock(item.productId(), item.quantity());
            if (updated == 0) {
                throw new InsufficientStockException("Insufficient stock for product: " + item.productName());
            }
        }

        // 7. Insert stock_movements per item
        for (SaleProposalDto.ItemRef item : proposal.items()) {
            String smId = "sm-" + UUID.randomUUID().toString().substring(0, 8);
            Product product = productRepo.findOwnedById(item.productId()).orElseThrow();
            StockMovement sm = new StockMovement(smId, product, -item.quantity(), "SALE", saleId, now);
            stockMovementRepo.save(sm);
        }

        // 8. Insert tasks from proposal
        List<String> taskIds = new ArrayList<>();
        if (proposal.tasks() != null) {
            for (TaskProposalDto taskDto : proposal.tasks()) {
                String taskId = "task-" + UUID.randomUUID().toString().substring(0, 8);
                Customer taskCust = null;
                if (taskDto.customerId() != null) {
                    taskCust = customerRepo.findOwnedById(taskDto.customerId()).orElse(customer);
                } else if ("PAYMENT_FOLLOWUP".equals(taskDto.type())) {
                    taskCust = customer;
                }

                OffsetDateTime dueAt = OffsetDateTime.parse(taskDto.dueAt());
                String prompt = "PAYMENT_FOLLOWUP".equals(taskDto.type())
                        ? "Did " + customer.getName() + " pay ₹" + formatMoney(taskDto.amount() != null ? taskDto.amount() : 0) + "?"
                        : null;

                Task task = new Task(taskId, business, taskDto.type(), taskDto.title(), dueAt, "PENDING", taskCust, taskDto.amount(), prompt, action.getId());
                taskRepo.save(task);
                taskIds.add(taskId);
            }
        }

        // 9. Insert audit_logs row, store result_json, set status EXECUTED
        String auditId = "aud-" + UUID.randomUUID().toString().substring(0, 8);
        AuditLog auditLog = new AuditLog(auditId, action, "CONFIRM", now);
        auditLogRepo.save(auditLog);

        int customerBalance = (int) customerService.computeBalance(customer.getId());

        String message;
        if (customerBalance > 0) {
            message = "Sale recorded. " + customer.getName() + " owes ₹" + formatMoney(customerBalance) + ".";
        } else if (customerBalance == 0) {
            message = "Sale recorded. " + customer.getName() + " owes ₹0.";
        } else {
            message = "Sale recorded. " + customer.getName() + " has a credit of ₹" + formatMoney(-customerBalance) + ".";
        }

        ConfirmResultDto.ResultDetails resultDetails = new ConfirmResultDto.ResultDetails(
                saleId,
                paymentId,
                customerBalance,
                taskIds
        );

        ConfirmResultDto confirmResult = new ConfirmResultDto(
                action.getId(),
                "EXECUTED",
                message,
                resultDetails
        );

        try {
            action.setResultJson(objectMapper.writeValueAsString(confirmResult));
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize confirmResult", e);
        }
        action.setStatus("EXECUTED");
        assistantActionRepo.save(action);

        return confirmResult;
    }

    private ConfirmResultDto executeConfirmPayment(AssistantAction action) {
        PaymentProposalDto proposal;
        try {
            proposal = objectMapper.readValue(action.getProposalJson(), PaymentProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new ValidationException("Corrupted proposal JSON for action: " + action.getId());
        }

        Business business = new Business();
        business.setId(TenantContext.businessId());

        Customer customer = customerRepo.findOwnedById(proposal.customer().id())
                .orElseThrow(() -> new ValidationException("Customer not found: " + proposal.customer().id()));

        OffsetDateTime now = OffsetDateTime.now(clock).atZoneSameInstant(ClockConfig.ZONE_KOLKATA).toOffsetDateTime();

        String paymentId = "pay-" + UUID.randomUUID().toString().substring(0, 8);
        Payment payment = new Payment(paymentId, business, customer, null, proposal.amount(), proposal.method(), now, action.getId());
        paymentRepo.save(payment);

        if (proposal.settlesTaskId() != null && !proposal.settlesTaskId().isBlank()) {
            taskRepo.findOwnedById(proposal.settlesTaskId()).ifPresent(task -> {
                if (!"DONE".equals(task.getStatus())) {
                    task.setStatus("DONE");
                    taskRepo.save(task);
                }
            });
        }

        String auditId = "aud-" + UUID.randomUUID().toString().substring(0, 8);
        AuditLog auditLog = new AuditLog(auditId, action, "CONFIRM", now);
        auditLogRepo.save(auditLog);

        int customerBalance = (int) customerService.computeBalance(customer.getId());

        String message;
        if (customerBalance == 0) {
            message = "Payment of ₹" + formatMoney(proposal.amount()) + " recorded. " + customer.getName() + "'s balance is ₹0.";
        } else if (customerBalance > 0) {
            message = "Payment of ₹" + formatMoney(proposal.amount()) + " recorded. " + customer.getName() + " owes ₹" + formatMoney(customerBalance) + ".";
        } else {
            message = "Payment of ₹" + formatMoney(proposal.amount()) + " recorded. " + customer.getName() + " has a credit of ₹" + formatMoney(-customerBalance) + ".";
        }

        ConfirmResultDto.ResultDetails resultDetails = new ConfirmResultDto.ResultDetails(
                null,
                paymentId,
                customerBalance,
                List.of()
        );

        ConfirmResultDto confirmResult = new ConfirmResultDto(
                action.getId(),
                "EXECUTED",
                message,
                resultDetails
        );

        try {
            action.setResultJson(objectMapper.writeValueAsString(confirmResult));
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize confirmResult", e);
        }
        action.setStatus("EXECUTED");
        assistantActionRepo.save(action);

        return confirmResult;
    }

    private ConfirmResultDto executeConfirmCreateTask(AssistantAction action) {
        TaskProposalDto proposal;
        try {
            proposal = objectMapper.readValue(action.getProposalJson(), TaskProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new ValidationException("Corrupted proposal JSON for action: " + action.getId());
        }

        Business business = new Business();
        business.setId(TenantContext.businessId());

        Customer customer = null;
        if (proposal.customerId() != null && !proposal.customerId().isBlank()) {
            customer = customerRepo.findOwnedById(proposal.customerId()).orElse(null);
        }

        OffsetDateTime now = OffsetDateTime.now(clock).atZoneSameInstant(ClockConfig.ZONE_KOLKATA).toOffsetDateTime();
        OffsetDateTime dueAt = (proposal.dueAt() != null && !proposal.dueAt().isBlank())
                ? OffsetDateTime.parse(proposal.dueAt())
                : now.plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0);

        String prompt = "PAYMENT_FOLLOWUP".equals(proposal.type()) && customer != null
                ? "Did " + customer.getName() + " pay ₹" + formatMoney(proposal.amount() != null ? proposal.amount() : 0) + "?"
                : null;

        String taskId = "task-" + UUID.randomUUID().toString().substring(0, 8);
        Task task = new Task(taskId, business, proposal.type(), proposal.title(), dueAt, "PENDING", customer, proposal.amount(), prompt, action.getId());
        taskRepo.save(task);

        String auditId = "aud-" + UUID.randomUUID().toString().substring(0, 8);
        AuditLog auditLog = new AuditLog(auditId, action, "CONFIRM", now);
        auditLogRepo.save(auditLog);

        ConfirmResultDto.ResultDetails resultDetails = new ConfirmResultDto.ResultDetails(
                null,
                null,
                null,
                List.of(taskId)
        );

        ConfirmResultDto confirmResult = new ConfirmResultDto(
                action.getId(),
                "EXECUTED",
                "Task created.",
                resultDetails
        );

        try {
            action.setResultJson(objectMapper.writeValueAsString(confirmResult));
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize confirmResult", e);
        }
        action.setStatus("EXECUTED");
        assistantActionRepo.save(action);

        return confirmResult;
    }

    public record SaleItemInput(String productId, int quantity) {}

    public record SaleCalculationResult(
            SaleProposalDto proposal,
            List<WarningDto> warnings
    ) {}

    public SaleCalculationResult computeSaleProposal(
            SaleProposalDto.CustomerRef customerRef,
            List<SaleItemInput> itemInputs,
            Integer totalAmountInput,
            Integer paidAmountInput,
            String paymentMethodInput,
            List<TaskProposalDto> inputTasks,
            List<WarningDto> initialWarnings
    ) {
        List<WarningDto> warnings = new ArrayList<>(initialWarnings);
        List<SaleProposalDto.ItemRef> items = new ArrayList<>();

        for (SaleItemInput item : itemInputs) {
            Product product = productRepo.findOwnedById(item.productId())
                    .orElseGet(() -> productRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId()).stream()
                            .filter(p -> p.getId().equals(item.productId()))
                            .findFirst()
                            .orElseThrow(() -> new ValidationException("Product not found: " + item.productId())));

            int qty = item.quantity();
            int remaining = product.getCurrentStock() - qty;
            if (remaining < product.getLowStockThreshold()) {
                warnings.add(new WarningDto("LOW_STOCK_AFTER", product.getName() + " will be low on stock (" + remaining + " remaining)"));
            }

            int unitPrice = product.getPrice();
            int lineTotal = qty * unitPrice;
            items.add(new SaleProposalDto.ItemRef(product.getId(), product.getName(), qty, unitPrice, lineTotal));
        }

        // Totals & Balances
        int calculatedSum = items.stream().mapToInt(SaleProposalDto.ItemRef::lineTotal).sum();
        int totalAmount = (totalAmountInput != null && totalAmountInput > 0)
                ? totalAmountInput
                : calculatedSum;

        if (totalAmountInput != null && totalAmountInput > 0 && totalAmountInput != calculatedSum) {
            warnings.add(new WarningDto("PRICE_MISMATCH", "Stated total (₹" + formatMoney(totalAmount) + ") differs from item total (₹" + formatMoney(calculatedSum) + ")"));
        }

        int paidAmount = paidAmountInput != null ? paidAmountInput : 0;
        int balanceAmount = totalAmount - paidAmount;

        String paymentMethod = paymentMethodInput;
        if (paidAmount == 0) {
            paymentMethod = null;
        } else if (paymentMethod == null || paymentMethod.isBlank()) {
            paymentMethod = "CASH";
            warnings.add(new WarningDto("METHOD_ASSUMED", "Payment method assumed as CASH"));
        }

        // Tasks
        List<TaskProposalDto> proposalTasks = new ArrayList<>();
        boolean hasPaymentFollowup = false;

        if (inputTasks != null) {
            for (TaskProposalDto t : inputTasks) {
                String type = t.type() != null ? t.type().toUpperCase() : "GENERAL";
                String title;
                String taskDueAt = t.dueAt();
                String taskCustomerId = t.customerId() != null ? t.customerId() : customerRef.id();
                Integer taskAmount = t.amount();

                if ("SUPPLIER_CALL".equals(type)) {
                    title = "Call supplier";
                    if (taskDueAt == null || taskDueAt.isBlank()) {
                        taskDueAt = nextDayAt(9, 0);
                    }
                } else if ("PAYMENT_FOLLOWUP".equals(type)) {
                    hasPaymentFollowup = true;
                    if (balanceAmount > 0) {
                        title = "Collect ₹" + formatMoney(balanceAmount) + " from " + customerRef.name();
                        taskCustomerId = customerRef.id();
                        taskAmount = balanceAmount;
                    } else {
                        title = (t.title() != null && !t.title().isBlank()) ? t.title() : "Collect payment from " + customerRef.name();
                    }
                    if (taskDueAt == null || taskDueAt.isBlank()) {
                        taskDueAt = nextDayAt(10, 0);
                    }
                } else {
                    title = (t.title() != null && !t.title().isBlank()) ? t.title() : "Task";
                    if (taskDueAt == null || taskDueAt.isBlank()) {
                        taskDueAt = nextDayAt(9, 0);
                    }
                }

                proposalTasks.add(new TaskProposalDto(type, title, taskDueAt, taskCustomerId, taskAmount));
            }
        }

        if (balanceAmount > 0 && !hasPaymentFollowup) {
            String dueAt = nextDayAt(10, 0);
            String title = "Collect ₹" + formatMoney(balanceAmount) + " from " + customerRef.name();
            proposalTasks.add(new TaskProposalDto("PAYMENT_FOLLOWUP", title, dueAt, customerRef.id(), balanceAmount));
        }

        SaleProposalDto proposal = new SaleProposalDto(
                customerRef,
                items,
                totalAmount,
                paidAmount,
                paymentMethod,
                balanceAmount,
                proposalTasks
        );

        return new SaleCalculationResult(proposal, warnings);
    }

    @Transactional
    public ProposedActionDto patchAction(String actionId, PatchActionRequestDto request) {
        AssistantAction action = assistantActionRepo.findOwnedById(actionId)
                .orElseThrow(() -> new ResourceNotFoundException("Action not found: " + actionId));

        if (!"PENDING_CONFIRMATION".equals(action.getStatus())) {
            throw new ActionNotPendingException("Action is not pending confirmation");
        }

        PatchActionRequestDto.PatchProposal patch = request.proposal();
        if (patch == null) {
            throw new ValidationException("Proposal body cannot be null");
        }

        return switch (action.getIntent()) {
            case "RECORD_SALE" -> patchRecordSale(action, patch);
            case "RECORD_PAYMENT" -> patchRecordPayment(action, patch);
            case "CREATE_TASK" -> patchCreateTask(action, patch);
            default -> throw new ValidationException("Unsupported intent for editing: " + action.getIntent());
        };
    }

    private ProposedActionDto patchRecordSale(AssistantAction action, PatchActionRequestDto.PatchProposal patch) {
        SaleProposalDto existingProposal;
        try {
            existingProposal = objectMapper.readValue(action.getProposalJson(), SaleProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize existing proposal", e);
        }

        List<WarningDto> initialWarnings = new ArrayList<>();

        // 1. Re-resolve customer (by id or name)
        SaleProposalDto.CustomerRef customerRef;
        if (patch.customer() != null) {
            String custId = patch.customer().id();
            String custName = patch.customer().name();
            Boolean isNew = patch.customer().isNew();

            if (custId != null && !custId.isBlank()) {
                Customer existing = customerRepo.findOwnedById(custId).orElse(null);
                if (existing != null) {
                    customerRef = new SaleProposalDto.CustomerRef(existing.getId(), existing.getName(), false);
                } else {
                    boolean newFlag = isNew != null ? isNew : true;
                    String finalName = custName != null ? custName : custId;
                    customerRef = new SaleProposalDto.CustomerRef(custId, finalName, newFlag);
                    if (newFlag) {
                        initialWarnings.add(new WarningDto("NEW_CUSTOMER", "Creating new customer: " + finalName));
                    }
                }
            } else if (custName != null && !custName.isBlank()) {
                List<Customer> allCustomers = customerRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());
                NameResolver.ResolutionResult<Customer> res = nameResolver.resolveCustomer(custName, allCustomers);
                if (res.getStatus() == NameResolver.ResolutionResult.Status.SINGLE) {
                    Customer matched = res.getMatches().get(0);
                    customerRef = new SaleProposalDto.CustomerRef(matched.getId(), matched.getName(), false);
                } else {
                    String newId = "cust-" + UUID.randomUUID().toString().substring(0, 8);
                    customerRef = new SaleProposalDto.CustomerRef(newId, custName, true);
                    initialWarnings.add(new WarningDto("NEW_CUSTOMER", "Creating new customer: " + custName));
                }
            } else {
                customerRef = existingProposal.customer();
            }
        } else {
            customerRef = existingProposal.customer();
        }

        // 2. Re-resolve items (by productId) and re-check stock
        List<SaleItemInput> itemInputs = new ArrayList<>();
        List<PatchActionRequestDto.PatchItem> patchItems = patch.items();
        if (patchItems == null || patchItems.isEmpty()) {
            patchItems = existingProposal.items().stream()
                    .map(it -> new PatchActionRequestDto.PatchItem(it.productId(), it.productName(), it.quantity(), null, null))
                    .toList();
        }

        for (PatchActionRequestDto.PatchItem item : patchItems) {
            Product product = productRepo.findOwnedById(item.productId())
                    .orElseGet(() -> productRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId()).stream()
                            .filter(p -> p.getId().equals(item.productId()))
                            .findFirst()
                            .orElseThrow(() -> new ValidationException("Product not found: " + item.productId())));

            int qty = item.quantity() != null ? item.quantity() : 1;
            if (product.getCurrentStock() < qty) {
                throw new InsufficientStockException("Only " + product.getCurrentStock() + " " + product.getName() + " in stock");
            }
            itemInputs.add(new SaleItemInput(product.getId(), qty));
        }

        // 3. Tasks: replace with the tasks sent by client (or keep existing if empty/null)
        List<TaskProposalDto> inputTasks;
        if (patch.tasks() != null && !patch.tasks().isEmpty()) {
            inputTasks = patch.tasks();
        } else if (existingProposal.tasks() != null) {
            inputTasks = existingProposal.tasks();
        } else {
            inputTasks = List.of();
        }

        Integer totalAmountInput = patch.totalAmount(); // null means recalculate from catalog prices
        Integer paidAmountInput = patch.paidAmount() != null ? patch.paidAmount() : existingProposal.paidAmount();
        String paymentMethodInput = patch.paymentMethod() != null ? patch.paymentMethod() : existingProposal.paymentMethod();

        SaleCalculationResult result = computeSaleProposal(
                customerRef,
                itemInputs,
                totalAmountInput,
                paidAmountInput,
                paymentMethodInput,
                inputTasks,
                initialWarnings
        );

        try {
            action.setProposalJson(objectMapper.writeValueAsString(result.proposal()));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize proposal", e);
        }
        assistantActionRepo.save(action);

        return new ProposedActionDto(
                action.getId(),
                "PENDING_CONFIRMATION",
                action.getIntent(),
                result.warnings(),
                result.proposal()
        );
    }

    private ProposedActionDto patchRecordPayment(AssistantAction action, PatchActionRequestDto.PatchProposal patch) {
        PaymentProposalDto existingProposal;
        try {
            existingProposal = objectMapper.readValue(action.getProposalJson(), PaymentProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize existing proposal", e);
        }

        int amount = existingProposal.amount();
        if (patch.amount() != null && patch.amount() > 0) {
            amount = patch.amount();
        } else if (patch.paidAmount() != null && patch.paidAmount() > 0) {
            amount = patch.paidAmount();
        }

        String method = existingProposal.method();
        if (patch.method() != null && !patch.method().isBlank()) {
            method = patch.method();
        } else if (patch.paymentMethod() != null && !patch.paymentMethod().isBlank()) {
            method = patch.paymentMethod();
        }

        int currentBalance = (int) customerService.computeBalance(existingProposal.customer().id());
        int balanceAfter = currentBalance - amount;

        List<WarningDto> warnings = new ArrayList<>();
        if (currentBalance > 0 && amount < currentBalance) {
            warnings.add(new WarningDto("PARTIAL_PAYMENT", "Payment of ₹" + formatMoney(amount) + " is less than outstanding balance of ₹" + formatMoney(currentBalance)));
        } else if (amount > currentBalance) {
            warnings.add(new WarningDto("OVERPAYMENT", "Payment of ₹" + formatMoney(amount) + " exceeds outstanding balance of ₹" + formatMoney(currentBalance)));
        }

        PaymentProposalDto updatedProposal = new PaymentProposalDto(
                existingProposal.customer(),
                amount,
                method,
                balanceAfter,
                existingProposal.settlesTaskId()
        );

        try {
            action.setProposalJson(objectMapper.writeValueAsString(updatedProposal));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize proposal", e);
        }
        assistantActionRepo.save(action);

        return new ProposedActionDto(
                action.getId(),
                "PENDING_CONFIRMATION",
                "RECORD_PAYMENT",
                warnings,
                updatedProposal
        );
    }

    private ProposedActionDto patchCreateTask(AssistantAction action, PatchActionRequestDto.PatchProposal patch) {
        TaskProposalDto existingProposal;
        try {
            existingProposal = objectMapper.readValue(action.getProposalJson(), TaskProposalDto.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize existing proposal", e);
        }

        String title = (patch.title() != null && !patch.title().isBlank())
                ? patch.title()
                : existingProposal.title();

        String dueAt = (patch.dueAt() != null && !patch.dueAt().isBlank())
                ? patch.dueAt()
                : existingProposal.dueAt();

        String type = (patch.type() != null && !patch.type().isBlank())
                ? patch.type()
                : existingProposal.type();

        TaskProposalDto updatedProposal = new TaskProposalDto(
                type,
                title,
                dueAt,
                existingProposal.customerId(),
                existingProposal.amount()
        );

        try {
            action.setProposalJson(objectMapper.writeValueAsString(updatedProposal));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize proposal", e);
        }
        assistantActionRepo.save(action);

        return new ProposedActionDto(
                action.getId(),
                "PENDING_CONFIRMATION",
                "CREATE_TASK",
                List.of(),
                updatedProposal
        );
    }

    @Transactional
    public CancelResultDto cancelAction(String actionId) {
        AssistantAction action = assistantActionRepo.findOwnedById(actionId)
                .orElseThrow(() -> new ResourceNotFoundException("Action not found: " + actionId));

        if ("EXECUTED".equals(action.getStatus())) {
            throw new ActionNotPendingException("Cannot cancel an executed action");
        }

        if ("CANCELLED".equals(action.getStatus())) {
            return new CancelResultDto(action.getId(), "CANCELLED");
        }

        action.setStatus("CANCELLED");
        assistantActionRepo.save(action);
        return new CancelResultDto(action.getId(), "CANCELLED");
    }

    // ── RECORD_SALE Pipeline ──────────────────────────────────────────────────

    private AssistantResponse handleRecordSale(String conversationId, String userMessage, LlmExtraction extraction) {
        List<WarningDto> warnings = new ArrayList<>();

        // 1. Resolve Customer
        List<Customer> allCustomers = customerRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());
        String extractedCustName = extraction.getCustomerName();
        NameResolver.ResolutionResult<Customer> custResult = nameResolver.resolveCustomer(extractedCustName, allCustomers);

        String customerId = null;
        String customerName = extractedCustName;
        boolean isNew = false;

        if (custResult.getStatus() == NameResolver.ResolutionResult.Status.MULTIPLE) {
            String options = custResult.getMatches().stream()
                    .map(Customer::getName)
                    .collect(Collectors.joining(" or "));
            String reply = "Which " + extractedCustName + ": " + options + "?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        } else if (custResult.getStatus() == NameResolver.ResolutionResult.Status.SINGLE) {
            Customer matched = custResult.getMatches().get(0);
            customerId = matched.getId();
            customerName = matched.getName();
            isNew = false;
        } else {
            // No match: new customer
            customerId = null;
            customerName = (extractedCustName != null && !extractedCustName.isBlank()) ? extractedCustName : "Customer";
            isNew = true;
            warnings.add(new WarningDto("NEW_CUSTOMER", "New customer: " + customerName));
        }

        // 2. Resolve Products & Check Stock
        List<Product> allProducts = productRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());
        Map<String, Product> productMap = allProducts.stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<SaleItemInput> itemInputs = new ArrayList<>();
        List<LlmExtraction.LlmItem> rawItems = extraction.getItems();

        if ((rawItems == null || rawItems.isEmpty()) && extraction.getProductName() != null) {
            LlmExtraction.LlmItem single = new LlmExtraction.LlmItem();
            single.setProductName(extraction.getProductName());
            single.setQuantity(1.0);
            rawItems = List.of(single);
        }

        if (rawItems != null) {
            for (LlmExtraction.LlmItem rawItem : rawItems) {
                NameResolver.ResolutionResult<Product> prodResult = nameResolver.resolveProduct(rawItem.getProductName(), allProducts);

                if (prodResult.getStatus() == NameResolver.ResolutionResult.Status.NONE) {
                    String reply = "I couldn't find '" + rawItem.getProductName() + "' in your products.";
                    recordTurn(conversationId, userMessage, reply);
                    return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
                }

                if (prodResult.getStatus() == NameResolver.ResolutionResult.Status.MULTIPLE) {
                    String options = prodResult.getMatches().stream()
                            .map(Product::getName)
                            .collect(Collectors.joining(" or "));
                    String reply = "Which product: " + options + "?";
                    recordTurn(conversationId, userMessage, reply);
                    return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
                }

                Product product = prodResult.getMatches().get(0);
                int qty = rawItem.getQuantity() != null ? (int) Math.round(rawItem.getQuantity()) : 1;

                if (product.getCurrentStock() < qty) {
                    String reply = "Only " + product.getCurrentStock() + " " + product.getName() + " in stock. Sell " + product.getCurrentStock() + " instead?";
                    recordTurn(conversationId, userMessage, reply);
                    return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
                }

                itemInputs.add(new SaleItemInput(product.getId(), qty));
            }
        }

        List<TaskProposalDto> inputTasks = new ArrayList<>();
        if (extraction.getTasks() != null) {
            for (LlmExtraction.LlmTask t : extraction.getTasks()) {
                inputTasks.add(new TaskProposalDto(t.getType(), t.getTitle(), t.getDueAt(), null, null));
            }
        }

        SaleProposalDto.CustomerRef customerRef = new SaleProposalDto.CustomerRef(customerId, customerName, isNew);
        SaleCalculationResult calcResult = computeSaleProposal(
                customerRef,
                itemInputs,
                extraction.getTotalAmount(),
                extraction.getPaidAmount(),
                extraction.getPaymentMethod(),
                inputTasks,
                warnings
        );

        SaleProposalDto proposal = calcResult.proposal();
        String reply = buildSaleReply(proposal);

        // Save AssistantAction (PENDING_CONFIRMATION)
        String actionId = "act-" + UUID.randomUUID().toString().substring(0, 8);
        savePendingAction(actionId, conversationId, "RECORD_SALE", proposal);

        recordTurn(conversationId, userMessage, reply);

        ProposedActionDto proposedAction = new ProposedActionDto(
                actionId,
                "PENDING_CONFIRMATION",
                "RECORD_SALE",
                calcResult.warnings(),
                proposal
        );

        return new AssistantResponse(conversationId, "PROPOSAL", reply, proposedAction);
    }

    // ── RECORD_PAYMENT Pipeline ───────────────────────────────────────────────

    private AssistantResponse handleRecordPayment(String conversationId, String userMessage,
                                                  LlmExtraction extraction, Task linkedTask) {
        List<WarningDto> warnings = new ArrayList<>();
        List<Customer> allCustomers = customerRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());

        // 1. Resolve Customer
        Customer customer = null;
        if (linkedTask != null && linkedTask.getCustomer() != null) {
            try {
                customer = linkedTask.getCustomer();
                customer.getName();
            } catch (Exception e) {
                customer = customerRepo.findOwnedById(linkedTask.getCustomer().getId()).orElse(null);
            }
        } else if (extraction.getCustomerName() != null && !extraction.getCustomerName().isBlank()) {
            NameResolver.ResolutionResult<Customer> custResult = nameResolver.resolveCustomer(extraction.getCustomerName(), allCustomers);
            if (custResult.getStatus() == NameResolver.ResolutionResult.Status.MULTIPLE) {
                String options = custResult.getMatches().stream().map(Customer::getName).collect(Collectors.joining(" or "));
                String reply = "Which " + extraction.getCustomerName() + ": " + options + "?";
                recordTurn(conversationId, userMessage, reply);
                return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
            } else if (custResult.getStatus() == NameResolver.ResolutionResult.Status.SINGLE) {
                customer = custResult.getMatches().get(0);
            } else {
                String reply = "I couldn't find a customer named '" + extraction.getCustomerName() + "'.";
                recordTurn(conversationId, userMessage, reply);
                return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
            }
        } else {
            String reply = "Which customer made this payment?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        // 2. Resolve Amount
        int amount;
        if (extraction.getPaidAmount() != null && extraction.getPaidAmount() > 0) {
            amount = extraction.getPaidAmount();
        } else if (extraction.getTotalAmount() != null && extraction.getTotalAmount() > 0) {
            amount = extraction.getTotalAmount();
        } else if (linkedTask != null && linkedTask.getAmount() != null && linkedTask.getAmount() > 0) {
            amount = linkedTask.getAmount();
        } else {
            String reply = "How much was paid?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        // 3. Resolve Payment Method
        String method = extraction.getPaymentMethod();
        if (method == null || method.isBlank()) {
            method = "CASH";
            warnings.add(new WarningDto("METHOD_ASSUMED", "Payment method assumed as CASH"));
        }

        // 4. Compute balanceAfter & Warnings
        int currentBalance = (int) customerService.computeBalance(customer.getId());
        int balanceAfter = currentBalance - amount;

        if (currentBalance > 0 && amount < currentBalance) {
            warnings.add(new WarningDto("PARTIAL_PAYMENT", "Payment of ₹" + formatMoney(amount) + " is less than outstanding balance of ₹" + formatMoney(currentBalance)));
        } else if (amount > currentBalance) {
            warnings.add(new WarningDto("OVERPAYMENT", "Payment of ₹" + formatMoney(amount) + " exceeds outstanding balance of ₹" + formatMoney(currentBalance)));
        }

        String settlesTaskId = (linkedTask != null) ? linkedTask.getId() : null;

        PaymentProposalDto proposal = new PaymentProposalDto(
                new PaymentProposalDto.CustomerRef(customer.getId(), customer.getName()),
                amount,
                method,
                balanceAfter,
                settlesTaskId
        );

        // 5. Reply template
        String reply = "Record ₹" + formatMoney(amount) + " " + method + " payment from "
                + customer.getName() + "? His balance will be ₹" + formatMoney(balanceAfter) + ".";

        // 6. Save Action
        String actionId = "act-" + UUID.randomUUID().toString().substring(0, 8);
        savePendingAction(actionId, conversationId, "RECORD_PAYMENT", proposal);

        recordTurn(conversationId, userMessage, reply);

        ProposedActionDto proposedAction = new ProposedActionDto(
                actionId,
                "PENDING_CONFIRMATION",
                "RECORD_PAYMENT",
                warnings,
                proposal
        );

        return new AssistantResponse(conversationId, "PROPOSAL", reply, proposedAction);
    }

    // ── CREATE_TASK Pipeline ──────────────────────────────────────────────────

    private AssistantResponse handleCreateTask(String conversationId, String userMessage, LlmExtraction extraction) {
        String type = "GENERAL";
        String title = "Task";
        String dueAt = nextDayAt(9, 0);
        String customerId = null;
        Integer amount = null;

        if (extraction.getTasks() != null && !extraction.getTasks().isEmpty()) {
            LlmExtraction.LlmTask t = extraction.getTasks().get(0);
            if (t.getType() != null) type = t.getType().toUpperCase();
            if (t.getTitle() != null && !t.getTitle().isBlank()) title = t.getTitle();
            if (t.getDueAt() != null && !t.getDueAt().isBlank()) dueAt = t.getDueAt();
        }

        if ("SUPPLIER_CALL".equals(type)) {
            title = "Call supplier";
        }

        TaskProposalDto proposal = new TaskProposalDto(type, title, dueAt, customerId, amount);
        String actionId = "act-" + UUID.randomUUID().toString().substring(0, 8);
        savePendingAction(actionId, conversationId, "CREATE_TASK", proposal);

        String reply = "Create task: \"" + title + "\"?";
        recordTurn(conversationId, userMessage, reply);

        ProposedActionDto proposedAction = new ProposedActionDto(
                actionId,
                "PENDING_CONFIRMATION",
                "CREATE_TASK",
                List.of(),
                proposal
        );
        return new AssistantResponse(conversationId, "PROPOSAL", reply, proposedAction);
    }

    // ── QUERY_BALANCE Pipeline ────────────────────────────────────────────────

    private AssistantResponse handleQueryBalance(String conversationId, String userMessage, LlmExtraction extraction) {
        String custQuery = extraction.getCustomerName();
        if (custQuery == null || custQuery.isBlank()) {
            String reply = "Which customer's balance would you like to check?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        List<Customer> allCustomers = customerRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());
        NameResolver.ResolutionResult<Customer> result = nameResolver.resolveCustomer(custQuery, allCustomers);

        if (result.getStatus() == NameResolver.ResolutionResult.Status.MULTIPLE) {
            String options = result.getMatches().stream().map(Customer::getName).collect(Collectors.joining(" or "));
            String reply = "Which " + custQuery + ": " + options + "?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        if (result.getStatus() == NameResolver.ResolutionResult.Status.NONE) {
            String reply = "I couldn't find a customer named '" + custQuery + "'.";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        Customer customer = result.getMatches().get(0);
        int balance = (int) customerService.computeBalance(customer.getId());

        String reply;
        if (balance > 0) {
            reply = customer.getName() + " owes ₹" + formatMoney(balance) + ".";
        } else if (balance == 0) {
            reply = customer.getName() + " owes ₹0.";
        } else {
            reply = customer.getName() + " has a credit of ₹" + formatMoney(-balance) + ".";
        }

        recordTurn(conversationId, userMessage, reply);
        return new AssistantResponse(conversationId, "ANSWER", reply, null);
    }

    // ── QUERY_STOCK Pipeline ──────────────────────────────────────────────────

    private AssistantResponse handleQueryStock(String conversationId, String userMessage, LlmExtraction extraction) {
        String prodQuery = extraction.getProductName();
        if ((prodQuery == null || prodQuery.isBlank()) && extraction.getItems() != null && !extraction.getItems().isEmpty()) {
            prodQuery = extraction.getItems().get(0).getProductName();
        }

        if (prodQuery == null || prodQuery.isBlank()) {
            String reply = "Which product's stock would you like to check?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        List<Product> allProducts = productRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId());
        NameResolver.ResolutionResult<Product> result = nameResolver.resolveProduct(prodQuery, allProducts);

        if (result.getStatus() == NameResolver.ResolutionResult.Status.NONE) {
            String reply = "I couldn't find '" + prodQuery + "' in your products.";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        if (result.getStatus() == NameResolver.ResolutionResult.Status.MULTIPLE) {
            String options = result.getMatches().stream().map(Product::getName).collect(Collectors.joining(" or "));
            String reply = "Which product: " + options + "?";
            recordTurn(conversationId, userMessage, reply);
            return new AssistantResponse(conversationId, "CLARIFICATION", reply, null);
        }

        Product product = result.getMatches().get(0);
        String reply = product.getName() + " has " + product.getCurrentStock() + " in stock.";

        recordTurn(conversationId, userMessage, reply);
        return new AssistantResponse(conversationId, "ANSWER", reply, null);
    }

    // ── UNKNOWN Intent ────────────────────────────────────────────────────────

    private AssistantResponse handleUnknown(String conversationId, String userMessage) {
        String reply = "I didn't understand that. Try a sale, a payment or a question.";
        recordTurn(conversationId, userMessage, reply);
        return new AssistantResponse(conversationId, "ANSWER", reply, null);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void savePendingAction(String actionId, String conversationId, String intent, Object proposal) {
        String proposalJson;
        try {
            proposalJson = objectMapper.writeValueAsString(proposal);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize proposal JSON", e);
            proposalJson = "{}";
        }

        OffsetDateTime now = OffsetDateTime.now(clock).atZoneSameInstant(ClockConfig.ZONE_KOLKATA).toOffsetDateTime();
        AssistantAction actionEntity = new AssistantAction(
                actionId,
                conversationId,
                intent,
                proposalJson,
                "PENDING_CONFIRMATION",
                null,
                now
        );
        actionEntity.setBusinessId(TenantContext.businessId());
        assistantActionRepo.save(actionEntity);
    }

    private void recordTurn(String conversationId, String userMessage, String assistantReply) {
        String key = conversationKey(conversationId);
        llmService.recordTurn(key, "user", userMessage);
        llmService.recordTurn(key, "model", assistantReply);
    }

    private String conversationKey(String conversationId) {
        String businessId = TenantContext.businessId();
        return SeedConfig.BIZ_ID.equals(businessId) ? conversationId : businessId + ":" + conversationId;
    }

    private String buildSaleReply(SaleProposalDto proposal) {
        StringBuilder sb = new StringBuilder("Sold ");
        List<SaleProposalDto.ItemRef> items = proposal.items();
        if (items.isEmpty()) {
            sb.append("items");
        } else {
            List<String> itemStrings = new ArrayList<>();
            for (SaleProposalDto.ItemRef item : items) {
                String name = item.productName().toLowerCase().replaceAll("\\s*\\([^)]*\\)", "").trim();
                if (item.quantity() > 1 && !name.endsWith("s")) {
                    name = name + "s";
                }
                itemStrings.add(item.quantity() + " " + name);
            }
            sb.append(String.join(", ", itemStrings));
        }

        if (proposal.customer() != null && proposal.customer().name() != null) {
            sb.append(" to ").append(proposal.customer().name());
        }

        sb.append(" for ₹").append(formatMoney(proposal.totalAmount()));

        if (proposal.paidAmount() > 0) {
            sb.append(", ₹").append(formatMoney(proposal.paidAmount())).append(" paid");
        }

        sb.append(". Confirm?");
        return sb.toString();
    }

    private String nextDayAt(int hour, int minute) {
        LocalDate tomorrow = LocalDate.now(clock).plusDays(1);
        OffsetDateTime dt = tomorrow.atTime(hour, minute).atZone(ClockConfig.ZONE_KOLKATA).toOffsetDateTime();
        return dt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private String formatMoney(int amount) {
        return String.format(Locale.US, "%,d", amount);
    }
}
