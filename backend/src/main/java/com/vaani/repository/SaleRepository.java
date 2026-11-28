package com.vaani.repository;

import com.vaani.entity.Sale;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface SaleRepository extends JpaRepository<Sale, String> {

    @Query("SELECT COALESCE(SUM(s.totalAmount), 0) FROM Sale s WHERE s.customer.id = :customerId AND s.business.id = :businessId")
    long sumTotalByCustomer(@Param("customerId") String customerId, @Param("businessId") String businessId);

    @Query("SELECT s FROM Sale s WHERE s.business.id = :bizId ORDER BY s.createdAt DESC")
    List<Sale> findRecent20(@Param("bizId") String bizId, Pageable pageable);

    @Query("SELECT COALESCE(SUM(s.totalAmount), 0) FROM Sale s WHERE s.business.id = :bizId AND s.createdAt >= :startOfDay AND s.createdAt < :endOfDay")
    long sumTodaySales(@Param("bizId") String bizId,
                       @Param("startOfDay") OffsetDateTime startOfDay,
                       @Param("endOfDay") OffsetDateTime endOfDay);

    List<Sale> findByCustomerIdAndBusinessIdOrderByCreatedAtAsc(String customerId, String businessId);
}
