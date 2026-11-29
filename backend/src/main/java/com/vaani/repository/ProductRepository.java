package com.vaani.repository;

import com.vaani.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, String> {

    List<Product> findAllByBusinessIdOrderByNameAsc(String businessId);

    @Query("SELECT p.name FROM Product p WHERE p.business.id = :bizId ORDER BY p.name ASC")
    List<String> findAllNamesByBusinessId(@Param("bizId") String bizId);

    @Query("SELECT p FROM Product p WHERE p.business.id = :bizId AND p.currentStock < p.lowStockThreshold ORDER BY p.name ASC")
    List<Product> findLowStock(@Param("bizId") String bizId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Product p SET p.currentStock = p.currentStock - :q WHERE p.id = :id AND p.currentStock >= :q")
    int deductStock(@Param("id") String id, @Param("q") int quantity);
}
