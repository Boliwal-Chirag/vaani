package com.vaani.repository;

import com.vaani.entity.Customer;
import com.vaani.config.TenantContext;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, String> {

    List<Customer> findAllByBusinessIdOrderByNameAsc(String businessId);
    Optional<Customer> findByIdAndBusinessId(String id, String businessId);

    default Optional<Customer> findOwnedById(String id) {
        String businessId = TenantContext.businessId();
        return findByIdAndBusinessId(id, businessId)
                .or(() -> findById(id).filter(c -> c.getBusiness() == null || businessId.equals(c.getBusiness().getId())));
    }

    @Query("SELECT c.name FROM Customer c WHERE c.business.id = :bizId ORDER BY c.name ASC")
    List<String> findAllNamesByBusinessId(@Param("bizId") String bizId);
}
