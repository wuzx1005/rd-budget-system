package com.rdbudget.repository;

import com.rdbudget.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Optional<AuditLog> findTopByActionAndEntityTypeAndEntityIdOrderByIdDesc(
            String action, String entityType, String entityId);
}
