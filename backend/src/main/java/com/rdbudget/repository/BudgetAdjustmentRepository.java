package com.rdbudget.repository;

import com.rdbudget.entity.BudgetAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface BudgetAdjustmentRepository
        extends JpaRepository<BudgetAdjustment, Long>, JpaSpecificationExecutor<BudgetAdjustment> {

    List<BudgetAdjustment> findByPairGroupOrderByAdjustIdAsc(String pairGroup);

    @Query("select coalesce(sum(a.delta), 0) from BudgetAdjustment a "
            + "where a.projectId = :projectId and a.subjectCode = :subjectCode and a.status = :status")
    BigDecimal sumDeltaBySubjectAndStatus(@Param("projectId") String projectId,
                                          @Param("subjectCode") String subjectCode,
                                          @Param("status") String status);

    @Query("select a.subjectCode, coalesce(sum(a.delta), 0) from BudgetAdjustment a "
            + "where a.projectId = :projectId and a.status = :status group by a.subjectCode")
    List<Object[]> sumDeltaBySubject(@Param("projectId") String projectId,
                                     @Param("status") String status);

    @Query("select a.subjectCode, count(a) from BudgetAdjustment a "
            + "where a.projectId = :projectId and a.status = :status group by a.subjectCode")
    List<Object[]> countBySubjectAndStatus(@Param("projectId") String projectId,
                                           @Param("status") String status);

    @Query("select coalesce(sum(a.delta), 0) from BudgetAdjustment a where a.status = :status")
    BigDecimal sumDeltaByStatus(@Param("status") String status);

    @Query("select a.projectId, a.subjectCode, coalesce(sum(a.delta), 0) from BudgetAdjustment a "
            + "where a.status = :status "
            + "and (:projectId is null or a.projectId = :projectId) "
            + "and (:subjectCode is null or a.subjectCode = :subjectCode) "
            + "group by a.projectId, a.subjectCode")
    List<Object[]> sumDeltaByProjectAndSubject(@Param("projectId") String projectId,
                                               @Param("subjectCode") String subjectCode,
                                               @Param("status") String status);
}
