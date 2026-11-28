package com.vaani.repository;

import com.vaani.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, String> {

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.customer.id = :customerId AND p.business.id = :businessId")
    long sumByCustomer(@Param("customerId") String customerId, @Param("businessId") String businessId);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.business.id = :bizId AND p.createdAt >= :startOfDay AND p.createdAt < :endOfDay")
    long sumTodayPayments(@Param("bizId") String bizId,
                          @Param("startOfDay") OffsetDateTime startOfDay,
                          @Param("endOfDay") OffsetDateTime endOfDay);

    List<Payment> findByCustomerIdAndBusinessIdOrderByCreatedAtDesc(String customerId, String businessId);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.sale.id = :saleId")
    long sumBySaleId(@Param("saleId") String saleId);
}
