package com.vaani.service;

import com.vaani.config.ClockConfig;
import com.vaani.config.TenantContext;
import com.vaani.dto.CustomerDetailDto;
import com.vaani.dto.CustomerDto;
import com.vaani.dto.LedgerEntryDto;
import com.vaani.entity.Customer;
import com.vaani.entity.Payment;
import com.vaani.entity.Sale;
import com.vaani.exception.ResourceNotFoundException;
import com.vaani.repository.CustomerRepository;
import com.vaani.repository.PaymentRepository;
import com.vaani.repository.SaleRepository;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepo;
    private final SaleRepository saleRepo;
    private final PaymentRepository paymentRepo;

    public CustomerService(CustomerRepository customerRepo,
                           SaleRepository saleRepo,
                           PaymentRepository paymentRepo) {
        this.customerRepo = customerRepo;
        this.saleRepo = saleRepo;
        this.paymentRepo = paymentRepo;
    }

    /** Compute balance = sum(sales) − sum(payments) for one customer. */
    public long computeBalance(String customerId) {
        long totalSales = saleRepo.sumTotalByCustomer(customerId, TenantContext.businessId());
        long totalPayments = paymentRepo.sumByCustomer(customerId, TenantContext.businessId());
        return totalSales - totalPayments;
    }

    public CustomerDto toDto(Customer c) {
        return new CustomerDto(c.getId(), c.getName(), c.getPhone(), computeBalance(c.getId()));
    }

    /**
     * All customers sorted by outstandingBalance descending, then name ascending
     * (API.md §4: "balance descending, then name").
     */
    public List<CustomerDto> findAll() {
        return customerRepo.findAllByBusinessIdOrderByNameAsc(TenantContext.businessId())
                .stream()
                .map(this::toDto)
                .sorted(Comparator.comparingLong(CustomerDto::outstandingBalance).reversed()
                        .thenComparing(CustomerDto::name))
                .toList();
    }

    /** Customer detail with ledger (newest first) or 404. */
    public CustomerDetailDto findById(String id) {
        Customer c = customerRepo.findOwnedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found: " + id));

        long balance = computeBalance(id);
        List<LedgerEntryDto> ledger = buildLedger(c);

        return new CustomerDetailDto(c.getId(), c.getName(), c.getPhone(), balance, ledger);
    }

    // -------------------------------------------------------------------------
    // Ledger builder
    // -------------------------------------------------------------------------

    private List<LedgerEntryDto> buildLedger(Customer c) {
        List<Sale> sales = saleRepo.findByCustomerIdAndBusinessIdOrderByCreatedAtAsc(
                c.getId(), TenantContext.businessId());
        List<Payment> payments = paymentRepo.findByCustomerIdAndBusinessIdOrderByCreatedAtDesc(
                c.getId(), TenantContext.businessId());

        // Merge into a single chronological stream (ascending)
        record RawEntry(String id, java.time.OffsetDateTime at, String type,
                        String description, int amount) {}

        List<RawEntry> raw = new ArrayList<>();

        for (Sale s : sales) {
            String desc = saleDescription(s);
            raw.add(new RawEntry(s.getId(), s.getCreatedAt(), "SALE", desc, s.getTotalAmount()));
        }

        for (Payment p : payments) {
            String desc = "Payment (" + p.getMethod() + ")";
            raw.add(new RawEntry(p.getId(), p.getCreatedAt(), "PAYMENT", desc, p.getAmount()));
        }

        // Sort ascending so we can compute running balance forward
        raw.sort(Comparator.comparing(RawEntry::at));

        // Walk forward, computing balanceAfter
        // SALE increases what customer owes (positive balance = debt)
        // PAYMENT decreases what customer owes
        int runningBalance = 0;
        List<LedgerEntryDto> entries = new ArrayList<>(raw.size());
        for (RawEntry entry : raw) {
            if ("SALE".equals(entry.type())) {
                runningBalance += entry.amount();
            } else {
                runningBalance -= entry.amount();
            }
            entries.add(new LedgerEntryDto(
                    entry.id(),
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                            entry.at().atZoneSameInstant(ClockConfig.ZONE_KOLKATA)),
                    entry.type(),
                    entry.description(),
                    entry.amount(),
                    runningBalance
            ));
        }

        // Reverse to newest-first (API.md §3: "ledger newest first")
        entries = entries.reversed();
        return entries;
    }

    private String saleDescription(Sale s) {
        List<?> items = s.getItems();
        if (items.isEmpty()) {
            return "Sale";
        }
        if (items.size() == 1) {
            var item = s.getItems().get(0);
            return item.getQuantity() + " \u00d7 " + item.getProduct().getName();
        }
        return items.size() + " items";
    }
}
