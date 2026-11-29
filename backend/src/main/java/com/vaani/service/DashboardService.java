package com.vaani.service;

import com.vaani.config.TenantContext;
import com.vaani.dto.CustomerDto;
import com.vaani.dto.DashboardDto;
import com.vaani.dto.ProductDto;
import com.vaani.repository.PaymentRepository;
import com.vaani.repository.ProductRepository;
import com.vaani.repository.SaleRepository;
import com.vaani.repository.TaskRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final SaleRepository saleRepo;
    private final PaymentRepository paymentRepo;
    private final ProductRepository productRepo;
    private final TaskRepository taskRepo;
    private final CustomerService customerService;
    private final ProductService productService;
    private final Clock clock;

    public DashboardService(SaleRepository saleRepo,
                            PaymentRepository paymentRepo,
                            ProductRepository productRepo,
                            TaskRepository taskRepo,
                            CustomerService customerService,
                            ProductService productService,
                            Clock clock) {
        this.saleRepo = saleRepo;
        this.paymentRepo = paymentRepo;
        this.productRepo = productRepo;
        this.taskRepo = taskRepo;
        this.customerService = customerService;
        this.productService = productService;
        this.clock = clock;
    }

    public DashboardDto getDashboard() {
        OffsetDateTime now = OffsetDateTime.now(clock);

        // Start-of-day and end-of-day in Asia/Kolkata, expressed as OffsetDateTime
        LocalDate today = now.toLocalDate();
        OffsetDateTime startOfDay = today.atStartOfDay(clock.getZone()).toOffsetDateTime();
        OffsetDateTime endOfDay = startOfDay.plusDays(1);

        long todaySales = saleRepo.sumTodaySales(TenantContext.businessId(), startOfDay, endOfDay);
        long todayCollected = paymentRepo.sumTodayPayments(TenantContext.businessId(), startOfDay, endOfDay);

        // All customers — already sorted balance desc, name asc
        List<CustomerDto> allCustomers = customerService.findAll();

        long totalOutstanding = allCustomers.stream()
                .mapToLong(CustomerDto::outstandingBalance)
                .filter(b -> b > 0)
                .sum();

        List<CustomerDto> topDebtors = allCustomers.stream()
                .filter(c -> c.outstandingBalance() > 0)
                // findAll already sorted balance desc, so just take first 3
                .limit(3)
                .toList();

        List<ProductDto> lowStock = productRepo.findLowStock(TenantContext.businessId())
                .stream()
                .map(productService::toDto)
                .toList();

        int dueTaskCount = taskRepo.findDueTasks(TenantContext.businessId(), now).size();

        return new DashboardDto(
                todaySales,
                todayCollected,
                totalOutstanding,
                lowStock,
                topDebtors,
                dueTaskCount
        );
    }
}
