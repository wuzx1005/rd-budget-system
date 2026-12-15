package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentBaselineDto;
import com.rdbudget.dto.ReconciliationDtos.ReconciliationDto;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private BudgetVersionRepository versionRepository;
    @Mock
    private BudgetBaselineRepository baselineRepository;
    @Mock
    private BudgetAdjustmentRepository adjustmentRepository;
    @Mock
    private ExpenseRequestRepository expenseRequestRepository;
    @Mock
    private AppConfigService appConfigService;

    @InjectMocks
    private ReconciliationService service;

    @Test
    void reconciliationCombinesCompanyBaselineWithApprovedDeltas() {
        stubProjectAndVersion();
        when(subjectRepository.findByEnabledOrderBySubjectCodeAsc(true)).thenReturn(List.of(
                subject("CERT", "认证费"), subject("SAMPLE", "样机")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(List.<Object[]>of(row("CERT", "50000.00"), row("SAMPLE", "0.00")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_CUSTOMER))
                .thenReturn(List.<Object[]>of(row("CERT", "2000.00")));
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of(row("CERT", "-10000.00"), row("SAMPLE", "10000.00")));
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of(count("CERT", 1L), count("SAMPLE", 1L)));
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_PENDING))
                .thenReturn(List.<Object[]>of());
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        ReconciliationDto result = service.reconciliation("R27001");

        assertEquals(2, result.items().size());
        ReconciliationDto.Item cert = result.items().get(0);
        assertEquals(new BigDecimal("50000.00"), cert.baselineCompany());
        assertEquals(new BigDecimal("2000.00"), cert.customerBaseline());
        assertEquals(new BigDecimal("-10000.00"), cert.adjustmentTotal());
        assertEquals(new BigDecimal("40000.00"), cert.adjustedBudget());
        assertEquals(new BigDecimal("0.00"), cert.occupied());
        assertEquals(new BigDecimal("0.00"), cert.incurred());
        assertEquals(new BigDecimal("40000.00"), cert.balance());
        assertEquals(1, cert.approvedAdjustCount());
        assertEquals("已批准 1 笔调整，累计 -10,000.00", cert.varianceNote());
        assertEquals(new BigDecimal("50000.00"), result.totals().adjustedBudget());
    }

    @Test
    void reconciliationDeductsOccupiedAndIncurredExpenseAmounts() {
        stubProjectAndVersion();
        when(subjectRepository.findByEnabledOrderBySubjectCodeAsc(true))
                .thenReturn(List.of(subject("CERT", "认证费")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(List.<Object[]>of(row("CERT", "50000.00")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_CUSTOMER))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_PENDING))
                .thenReturn(List.<Object[]>of());
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001", DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(List.<Object[]>of(row("CERT", "3000.00")));
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001", List.of(DomainConstants.EXPENSE_PAID)))
                .thenReturn(List.<Object[]>of(row("CERT", "1000.00")));
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        ReconciliationDto result = service.reconciliation("R27001");

        ReconciliationDto.Item cert = result.items().get(0);
        assertEquals(new BigDecimal("3000.00"), cert.occupied());
        assertEquals(new BigDecimal("1000.00"), cert.incurred());
        assertEquals(new BigDecimal("46000.00"), cert.balance());
        assertEquals(new BigDecimal("3000.00"), result.totals().occupied());
        assertEquals(new BigDecimal("1000.00"), result.totals().incurred());
        assertEquals(new BigDecimal("46000.00"), result.totals().balance());
    }

    @Test
    void varianceNoteMentionsPendingAdjustments() {
        stubProjectAndVersion();
        when(subjectRepository.findByEnabledOrderBySubjectCodeAsc(true))
                .thenReturn(List.of(subject("CERT", "认证费")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(List.<Object[]>of(row("CERT", "50000.00")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_CUSTOMER))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_PENDING))
                .thenReturn(List.<Object[]>of(count("CERT", 2L)));
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        ReconciliationDto result = service.reconciliation("R27001");

        assertEquals("另有 2 笔待审批（不计入）", result.items().get(0).varianceNote());
        assertEquals(new BigDecimal("50000.00"), result.items().get(0).balance());
    }

    @Test
    void adjustmentBaselineComputesTransferCap() {
        stubProjectAndVersion();
        when(subjectRepository.findByEnabledOrderBySubjectCodeAsc(true))
                .thenReturn(List.of(subject("CERT", "认证费")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(List.<Object[]>of(row("CERT", "50000.00")));
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of(row("CERT", "-10000.00")));
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        AdjustmentBaselineDto result = service.adjustmentBaseline("R27001");

        assertEquals(new BigDecimal("40000.00"), result.items().get(0).adjustedBudget());
        assertEquals(new BigDecimal("8000.00"), result.items().get(0).transferCap());
        assertEquals("V1.0", result.versionLabel());
    }

    @Test
    void exportCsvStartsWithBomAndContainsTotals() {
        stubProjectAndVersion();
        when(subjectRepository.findByEnabledOrderBySubjectCodeAsc(true))
                .thenReturn(List.of(subject("CERT", "认证费")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(List.<Object[]>of(row("CERT", "50000.00")));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 1, DomainConstants.BEAR_PARTY_CUSTOMER))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.<Object[]>of());
        when(adjustmentRepository.countBySubjectAndStatus("R27001", DomainConstants.ADJUST_PENDING))
                .thenReturn(List.<Object[]>of());
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        ReconciliationService.CsvExport export = service.exportCsv("R27001");
        String content = new String(export.content(), StandardCharsets.UTF_8);

        assertTrue(content.startsWith("\uFEFF科目编码,科目名称"));
        assertTrue(content.contains("合计"));
        assertTrue(export.filename().startsWith("reconciliation-R27001-"));
        assertTrue(export.filename().endsWith(".csv"));
    }

    @Test
    void requiresEffectiveVersion() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setProjectName("测试项目");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(eq("R27001"), anyList()))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reconciliation("R27001"));

        assertEquals("NO_EFFECTIVE_BASELINE", ex.getCode());
    }

    private void stubProjectAndVersion() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setProjectName("测试项目");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        BudgetVersion version = new BudgetVersion();
        version.setProjectId("R27001");
        version.setVersion(1);
        version.setStatus(DomainConstants.BUDGET_APPROVED);
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(eq("R27001"), anyList()))
                .thenReturn(Optional.of(version));
    }

    private Subject subject(String code, String name) {
        Subject subject = new Subject();
        subject.setSubjectCode(code);
        subject.setSubjectName(name);
        subject.setEnabled(true);
        return subject;
    }

    private Object[] row(String code, String amount) {
        return new Object[]{code, new BigDecimal(amount)};
    }

    private Object[] count(String code, long count) {
        return new Object[]{code, count};
    }
}
