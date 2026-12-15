package com.rdbudget.repository;

import com.rdbudget.entity.Settlement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    Optional<Settlement> findFirstByProjectIdOrderBySettlementIdDesc(String projectId);

    Page<Settlement> findByProjectId(String projectId, Pageable pageable);

    List<Settlement> findByProjectIdInOrderBySettlementIdDesc(Collection<String> projectIds);
}
