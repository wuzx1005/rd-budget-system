package com.rdbudget.repository;

import com.rdbudget.entity.BudgetVersion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BudgetVersionRepository extends JpaRepository<BudgetVersion, Long> {

    List<BudgetVersion> findByProjectIdOrderByVersionDesc(String projectId);

    boolean existsByProjectId(String projectId);

    boolean existsByProjectIdAndStatusIn(String projectId, Collection<String> statuses);

    Optional<BudgetVersion> findFirstByProjectIdAndStatusInOrderByVersionDesc(String projectId, Collection<String> statuses);

    Optional<BudgetVersion> findByProjectIdAndVersion(String projectId, Integer version);

    List<BudgetVersion> findByProjectIdAndStatus(String projectId, String status);

    Page<BudgetVersion> findByStatus(String status, Pageable pageable);

    @Query("select coalesce(max(v.version), 0) from BudgetVersion v where v.projectId = :projectId")
    int findMaxVersion(@Param("projectId") String projectId);
}
