package com.rdbudget.repository;

import com.rdbudget.entity.ExpenseRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface ExpenseRequestRepository
        extends JpaRepository<ExpenseRequest, Long>, JpaSpecificationExecutor<ExpenseRequest> {

    @Query("select coalesce(sum(e.amount), 0) from ExpenseRequest e "
            + "where e.projectId = :projectId and e.subjectCode = :subjectCode and e.status in :statuses")
    BigDecimal sumAmountByProjectSubjectAndStatuses(@Param("projectId") String projectId,
                                                    @Param("subjectCode") String subjectCode,
                                                    @Param("statuses") List<String> statuses);

    @Query("select e.subjectCode, coalesce(sum(e.amount), 0) from ExpenseRequest e "
            + "where e.projectId = :projectId and e.status in :statuses group by e.subjectCode")
    List<Object[]> sumBySubjectAndStatuses(@Param("projectId") String projectId,
                                           @Param("statuses") List<String> statuses);

    @Query("select coalesce(sum(e.amount), 0) from ExpenseRequest e where e.status in :statuses")
    BigDecimal sumAmountByStatuses(@Param("statuses") List<String> statuses);

    @Query("select e.projectId, e.subjectCode, coalesce(sum(e.amount), 0) from ExpenseRequest e "
            + "where e.status in :statuses "
            + "and (:projectId is null or e.projectId = :projectId) "
            + "and (:subjectCode is null or e.subjectCode = :subjectCode) "
            + "group by e.projectId, e.subjectCode")
    List<Object[]> sumByProjectAndSubjectAndStatuses(@Param("projectId") String projectId,
                                                     @Param("subjectCode") String subjectCode,
                                                     @Param("statuses") List<String> statuses);

    List<ExpenseRequest> findByProjectIdAndSubjectCodeAndStatusInOrderByCreatedAtDescRequestIdDesc(
            String projectId, String subjectCode, List<String> statuses);

    List<ExpenseRequest> findByProjectIdAndSubjectCodeAndStatusOrderByPaidAtDescRequestIdDesc(
            String projectId, String subjectCode, String status);
}
