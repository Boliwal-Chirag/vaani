package com.vaani.repository;

import com.vaani.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface TaskRepository extends JpaRepository<Task, String> {

    List<Task> findByBusinessIdAndStatusOrderByDueAtAsc(String businessId, String status);

    @Query("SELECT t FROM Task t WHERE t.business.id = :bizId AND t.status = 'PENDING' AND t.dueAt <= :now ORDER BY t.dueAt ASC")
    List<Task> findDueTasks(@Param("bizId") String bizId, @Param("now") OffsetDateTime now);

    @Query("SELECT t FROM Task t LEFT JOIN FETCH t.customer WHERE t.id = :id")
    java.util.Optional<Task> findByIdWithCustomer(@Param("id") String id);
}
