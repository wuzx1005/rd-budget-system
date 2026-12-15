package com.rdbudget.repository;

import com.rdbudget.entity.BudgetBaseline;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface BudgetBaselineRepository extends JpaRepository<BudgetBaseline, Long> {

    List<BudgetBaseline> findByProjectIdAndVersionOrderBySubjectCodeAscPhaseAscMonthAscBearPartyAsc(
            String projectId, Integer version);

    @Query("select coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.projectId = :projectId and b.version = :version")
    BigDecimal sumAmount(@Param("projectId") String projectId, @Param("version") Integer version);

    @Query("select count(b) from BudgetBaseline b where b.projectId = :projectId and b.version = :version")
    long countLines(@Param("projectId") String projectId, @Param("version") Integer version);

    @Query("select coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.projectId = :projectId and b.version = :version and b.subjectCode = :subjectCode")
    BigDecimal sumSubjectAmount(@Param("projectId") String projectId, @Param("version") Integer version,
                                @Param("subjectCode") String subjectCode);

    @Query("select b.subjectCode, coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.projectId = :projectId and b.version = :version group by b.subjectCode")
    List<Object[]> sumBySubject(@Param("projectId") String projectId, @Param("version") Integer version);

    @Query("select coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.projectId = :projectId and b.version = :version and b.subjectCode = :subjectCode "
            + "and b.bearParty = :bearParty")
    BigDecimal sumSubjectAmountByBearParty(@Param("projectId") String projectId,
                                           @Param("version") Integer version,
                                           @Param("subjectCode") String subjectCode,
                                           @Param("bearParty") String bearParty);

    @Query("select b.subjectCode, coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.projectId = :projectId and b.version = :version and b.bearParty = :bearParty "
            + "group by b.subjectCode")
    List<Object[]> sumBySubjectAndBearParty(@Param("projectId") String projectId,
                                            @Param("version") Integer version,
                                            @Param("bearParty") String bearParty);

    @Modifying
    @Query("delete from BudgetBaseline b where b.projectId = :projectId and b.version = :version "
            + "and b.month = :month and b.bearParty = :bearParty")
    int deleteSlice(@Param("projectId") String projectId, @Param("version") Integer version,
                    @Param("month") String month, @Param("bearParty") String bearParty);

    @Modifying
    @Query("update BudgetBaseline b set b.status = :status "
            + "where b.projectId = :projectId and b.version = :version")
    int updateStatus(@Param("projectId") String projectId, @Param("version") Integer version,
                     @Param("status") String status);

    @Modifying
    @Query("update BudgetBaseline b set b.status = :status, b.approvedBy = :approvedBy, b.approvedAt = :approvedAt "
            + "where b.projectId = :projectId and b.version = :version")
    int approveVersion(@Param("projectId") String projectId, @Param("version") Integer version,
                       @Param("status") String status, @Param("approvedBy") String approvedBy,
                       @Param("approvedAt") LocalDateTime approvedAt);

    @Query("select coalesce(sum(b.amount), 0) from BudgetBaseline b, BudgetVersion v "
            + "where v.projectId = b.projectId and v.version = b.version and v.status = '已批准'")
    BigDecimal sumApprovedTotal();

    @Query("select b.projectId, b.subjectCode, coalesce(sum(b.amount), 0) from BudgetBaseline b "
            + "where b.bearParty = :bearParty "
            + "and b.version = (select max(v.version) from BudgetVersion v "
            + "where v.projectId = b.projectId and v.status in :effectiveStatuses) "
            + "and (:projectId is null or b.projectId = :projectId) "
            + "and (:subjectCode is null or b.subjectCode = :subjectCode) "
            + "and (:phase is null or b.phase = :phase) "
            + "and (:month is null or b.month = :month) "
            + "group by b.projectId, b.subjectCode")
    List<Object[]> sumEffectiveBySubject(@Param("bearParty") String bearParty,
                                         @Param("effectiveStatuses") List<String> effectiveStatuses,
                                         @Param("projectId") String projectId,
                                         @Param("subjectCode") String subjectCode,
                                         @Param("phase") String phase,
                                         @Param("month") String month);

    @Query("select coalesce(sum(b.amount), 0) from BudgetBaseline b, BudgetVersion v "
            + "where v.projectId = b.projectId and v.version = b.version and v.status in :statuses "
            + "and b.bearParty = :bearParty")
    BigDecimal sumEffectiveAmountByBearParty(@Param("statuses") java.util.List<String> statuses,
                                             @Param("bearParty") String bearParty);
}
