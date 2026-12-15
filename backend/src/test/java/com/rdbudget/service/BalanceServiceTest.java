package com.rdbudget.service;

import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.BalanceDtos.BalanceDrilldownDto;
import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.ExpenseRequest;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BalanceServiceTest {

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

    @InjectMocks
    private BalanceService service;

    @Test
    void returnsZeroBalanceWhenNoEffectiveVersion() {
        when(projectRepository.existsById("R27001")).thenReturn(true);
        when(subjectRepository.findById("HR")).thenReturn(Optional.of(subject("HR", "人力")));
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(anyString(),
                org.mockito.ArgumentMatchers.anyList())).thenReturn(Optional.empty());

        BalanceDto dto = service.getBalance("R27001", "HR");

        assertNull(dto.version());
        assertEquals("人力", dto.subjectName());
        assertEquals(0, dto.baseline().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.adjustedBudget().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.available().compareTo(BigDecimal.ZERO));
        assertFalse(dto.overSpentFlag());
    }

    @Test
    void combinesCompanyBaselineApprovedDeltaAndExpenseSums() {
        stubEffectiveVersion();
        when(baselineRepository.sumSubjectAmountByBearParty("R27001", 1, "HR", DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(new BigDecimal("5000.00"));
        when(baselineRepository.sumSubjectAmountByBearParty("R27001", 1, "HR", DomainConstants.BEAR_PARTY_CUSTOMER))
                .thenReturn(new BigDecimal("200.00"));
        when(adjustmentRepository.sumDeltaBySubjectAndStatus("R27001", "HR", DomainConstants.ADJUST_APPROVED))
                .thenReturn(new BigDecimal("1000.00"));
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(new BigDecimal("1500.00"));
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", List.of(DomainConstants.EXPENSE_PAID)))
                .thenReturn(new BigDecimal("500.00"));

        BalanceDto dto = service.getBalance("R27001", "HR");

        assertEquals(1, dto.version());
        assertEquals("V1.0", dto.versionLabel());
        assertEquals(new BigDecimal("6000.00"), dto.adjustedBudget());
        assertEquals(new BigDecimal("6000.00"), dto.baseline());
        assertEquals(new BigDecimal("5000.00"), dto.baselineCompany());
        assertEquals(new BigDecimal("1000.00"), dto.adjustmentTotal());
        assertEquals(new BigDecimal("200.00"), dto.customerBaseline());
        assertEquals(new BigDecimal("1500.00"), dto.occupied());
        assertEquals(new BigDecimal("500.00"), dto.incurred());
        assertEquals(new BigDecimal("2000.00"), dto.used());
        assertEquals(new BigDecimal("4000.00"), dto.available());
        assertFalse(dto.overSpentFlag());
        assertEquals(new BigDecimal("0.00"), dto.overSpent());
    }

    @Test
    void flagsOverSpentWhenAvailableNegative() {
        stubEffectiveVersion();
        when(baselineRepository.sumSubjectAmountByBearParty("R27001", 1, "HR", DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(new BigDecimal("1000.00"));
        when(adjustmentRepository.sumDeltaBySubjectAndStatus("R27001", "HR", DomainConstants.ADJUST_APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(new BigDecimal("1500.00"));
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", List.of(DomainConstants.EXPENSE_PAID)))
                .thenReturn(BigDecimal.ZERO);

        BalanceDto dto = service.getBalance("R27001", "HR");

        assertEquals(new BigDecimal("-500.00"), dto.available());
        assertEquals(new BigDecimal("500.00"), dto.overSpent());
        assertTrue(dto.overSpentFlag());
    }

    @Test
    void drilldownListsOccupiedAndIncurredItems() {
        stubEffectiveVersion();
        when(baselineRepository.sumSubjectAmountByBearParty("R27001", 1, "HR", DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(new BigDecimal("5000.00"));
        when(adjustmentRepository.sumDeltaBySubjectAndStatus("R27001", "HR", DomainConstants.ADJUST_APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(new BigDecimal("1000.00"));
        when(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                "R27001", "HR", List.of(DomainConstants.EXPENSE_PAID)))
                .thenReturn(new BigDecimal("500.00"));
        ExpenseRequest occupied = expense(1L, DomainConstants.EXPENSE_PENDING, "1000.00");
        occupied.setCreatedAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        ExpenseRequest paid = expense(2L, DomainConstants.EXPENSE_PAID, "500.00");
        paid.setCreatedAt(LocalDateTime.of(2026, 12, 2, 10, 0));
        paid.setPaidAt(LocalDateTime.of(2026, 12, 3, 10, 0));
        when(expenseRequestRepository.findByProjectIdAndSubjectCodeAndStatusInOrderByCreatedAtDescRequestIdDesc(
                "R27001", "HR", DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(List.of(occupied));
        when(expenseRequestRepository.findByProjectIdAndSubjectCodeAndStatusOrderByPaidAtDescRequestIdDesc(
                "R27001", "HR", DomainConstants.EXPENSE_PAID))
                .thenReturn(List.of(paid));

        BalanceDrilldownDto result = service.drilldown("R27001", "HR");

        assertEquals(1, result.occupiedItems().size());
        assertEquals(1L, result.occupiedItems().get(0).requestId());
        assertEquals(new BigDecimal("1000.00"), result.occupiedItems().get(0).amount());
        assertEquals(1, result.incurredItems().size());
        assertEquals(LocalDateTime.of(2026, 12, 3, 10, 0), result.incurredItems().get(0).paidAt());
        assertEquals(new BigDecimal("1000.00"), result.occupiedTotal());
        assertEquals(new BigDecimal("500.00"), result.incurredTotal());
        assertEquals(new BigDecimal("3500.00"), result.available());
    }

    private void stubEffectiveVersion() {
        BudgetVersion version = new BudgetVersion();
        version.setId(1L);
        version.setProjectId("R27001");
        version.setVersion(1);
        version.setStatus(DomainConstants.BUDGET_APPROVED);
        when(projectRepository.existsById("R27001")).thenReturn(true);
        when(subjectRepository.findById("HR")).thenReturn(Optional.of(subject("HR", "人力")));
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(anyString(),
                org.mockito.ArgumentMatchers.anyList())).thenReturn(Optional.of(version));
    }

    private Subject subject(String code, String name) {
        Subject subject = new Subject();
        subject.setSubjectCode(code);
        subject.setSubjectName(name);
        subject.setEnabled(true);
        return subject;
    }

    private ExpenseRequest expense(Long id, String status, String amount) {
        ExpenseRequest request = new ExpenseRequest();
        request.setRequestId(id);
        request.setProjectId("R27001");
        request.setSubjectCode("HR");
        request.setStatus(status);
        request.setAmount(new BigDecimal(amount));
        request.setApplicant("applicant");
        request.setDept("研发部");
        return request;
    }
}
