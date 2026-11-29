package com.vaani.repository;

import com.vaani.entity.AssistantAction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AssistantActionRepository extends JpaRepository<AssistantAction, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AssistantAction a WHERE a.id = :id")
    Optional<AssistantAction> findByIdForUpdate(@Param("id") String id);
}
