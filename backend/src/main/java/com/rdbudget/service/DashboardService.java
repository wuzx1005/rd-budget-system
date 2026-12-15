package com.rdbudget.service;

import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.DashboardSummary;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class DashboardService {

    private static final List<String> EFFECTIVE_STATUSES =
            List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN);
    private static final List<String> PAID_STATUSES = List.of(DomainConstants.EXPENSE_PAID);

    private final ProjectRepository projectRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ExpenseRequestRepository expenseRequestRepository;

    public DashboardService(ProjectRepository projectRepository,
                            BudgetBaselineRepository baselineRepository,
                            BudgetAdjustmentRepository adjustmentRepository,
                            ExpenseRequestRepository expenseRequestRepository) {
        this.projectRepository = projectRepository;
        this.baselineRepository = baselineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.expenseRequestRepository = expenseRequestRepository;
    }

    public DashboardSummary summary() {
        BigDecimal approvedTotal = scale2(orZero(baselineRepository.sumApprovedTotal()));
        BigDecimal effectiveCompany = scale2(orZero(baselineRepository
                .sumEffectiveAmountByBearParty(EFFECTIVE_STATUSES, DomainConstants.BEAR_PARTY_COMPANY)));
        BigDecimal adjustmentTotal = scale2(orZero(adjustmentRepository
                .sumDeltaByStatus(DomainConstants.ADJUST_APPROVED)));
        BigDecimal occupied = scale2(orZero(expenseRequestRepository
                .sumAmountByStatuses(DomainConstants.EXPENSE_OCCUPIED_STATUSES)));
        BigDecimal incurred = scale2(orZero(expenseRequestRepository
                .sumAmountByStatuses(PAID_STATUSES)));
        BigDecimal availableTotal = scale2(effectiveCompany.add(adjustmentTotal)
                .subtract(occupied).subtract(incurred));
        return new DashboardSummary(projectRepository.count(), approvedTotal, availableTotal, 0L);
    }

    private BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal scale2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
