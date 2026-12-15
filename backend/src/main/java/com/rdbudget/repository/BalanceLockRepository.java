package com.rdbudget.repository;

import com.rdbudget.entity.BalanceLock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface BalanceLockRepository extends JpaRepository<BalanceLock, BalanceLock.Key> {

    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query(value = "INSERT IGNORE INTO balance_lock (project_id, subject_code) VALUES (:projectId, :subjectCode)",
            nativeQuery = true)
    int ensureLockRow(@Param("projectId") String projectId, @Param("subjectCode") String subjectCode);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT * FROM balance_lock WHERE project_id = :projectId AND subject_code = :subjectCode FOR UPDATE",
            nativeQuery = true)
    Optional<BalanceLock> lockForUpdate(@Param("projectId") String projectId,
                                        @Param("subjectCode") String subjectCode);
}
