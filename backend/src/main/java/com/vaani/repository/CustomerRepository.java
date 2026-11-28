package com.vaani.repository;

import com.vaani.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CustomerRepository extends JpaRepository<Customer, String> {

    List<Customer> findAllByBusinessIdOrderByNameAsc(String businessId);

    @Query("SELECT c.name FROM Customer c WHERE c.business.id = :bizId ORDER BY c.name ASC")
    List<String> findAllNamesByBusinessId(@Param("bizId") String bizId);
}
