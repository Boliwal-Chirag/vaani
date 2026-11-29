package com.vaani.service;

import com.vaani.config.ClockConfig;
import com.vaani.config.TenantContext;
import com.vaani.dto.SaleDto;
import com.vaani.dto.SaleItemDto;
import com.vaani.entity.Sale;
import com.vaani.repository.PaymentRepository;
import com.vaani.repository.SaleRepository;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SaleService {

    private final SaleRepository saleRepo;
    private final PaymentRepository paymentRepo;

    public SaleService(SaleRepository saleRepo, PaymentRepository paymentRepo) {
        this.saleRepo = saleRepo;
        this.paymentRepo = paymentRepo;
    }

    /** Most recent 20 sales, newest first. */
    public List<SaleDto> findRecent() {
        return saleRepo.findRecent20(TenantContext.businessId(), PageRequest.of(0, 20))
                .stream()
                .map(this::toDto)
                .toList();
    }

    private SaleDto toDto(Sale s) {
        int paidAmount = (int) paymentRepo.sumBySaleId(s.getId());
        int balanceAmount = s.getTotalAmount() - paidAmount;

        List<SaleItemDto> items = s.getItems().stream()
                .map(i -> new SaleItemDto(
                        i.getProduct().getId(),
                        i.getProduct().getName(),
                        i.getQuantity(),
                        i.getUnitPrice(),
                        i.getQuantity() * i.getUnitPrice()
                ))
                .toList();

        return new SaleDto(
                s.getId(),
                DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                        s.getCreatedAt().atZoneSameInstant(ClockConfig.ZONE_KOLKATA)),
                s.getCustomer().getId(),
                s.getCustomer().getName(),
                items,
                s.getTotalAmount(),
                paidAmount,
                balanceAmount
        );
    }
}
