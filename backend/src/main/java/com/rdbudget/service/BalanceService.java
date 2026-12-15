package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.BalanceDtos.BalanceDrilldownDto;
import com.rdbudget.dto.BalanceDtos.BalanceDrilldownDto.IncurredItem;
import com.rdbudget.dto.BalanceDtos.BalanceDrilldownDto.OccupiedItem;
import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.dto.BalanceDtos.ProjectBalancesDto;
import com.rdbudget.dto.BalanceDtos.ProjectBalancesDto.Item;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.ExpenseRequest;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class BalanceService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final List<String> EFFECTIVE_STATUSES =
            List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN);
    private static final List<String> PAID_STATUSES = List.of(DomainConstants.EXPENSE_PAID);

    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final BudgetVersionRepository versionRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ExpenseRequestRepository expenseRequestRepository;

    public BalanceService(ProjectRepository projectRepository, SubjectRepository subjectRepository,
                          BudgetVersionRepository versionRepository,
                          BudgetBaselineRepository baselineRepository,
                          BudgetAdjustmentRepository adjustmentRepository,
                          ExpenseRequestRepository expenseRequestRepository) {
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.versionRepository = versionRepository;
        this.baselineRepository = baselineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.expenseRequestRepository = expenseRequestRepository;
    }

    public BalanceDto getBalance(String projectId, String subjectCode) {
        if (!projectRepository.existsById(projectId)) {
            throw BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在");
        }
        Subject subject = subjectRepository.findById(subjectCode)
                .orElseThrow(() -> BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在"));
        BudgetVersion effective = effectiveVersion(projectId);
        if (effective == null) {
            return zeroBalance(projectId, subject, null, null);
        }
        int version = effective.getVersion();
        BigDecimal baselineCompany = scale2(sumOrZero(baselineRepository.sumSubjectAmountByBearParty(
                projectId, version, subjectCode, DomainConstants.BEAR_PARTY_COMPANY)));
        BigDecimal adjustmentTotal = scale2(sumOrZero(adjustmentRepository.sumDeltaBySubjectAndStatus(
                projectId, subjectCode, DomainConstants.ADJUST_APPROVED)));
        BigDecimal adjustedBudget = scale2(baselineCompany.add(adjustmentTotal));
        BigDecimal customerBaseline = scale2(sumOrZero(baselineRepository.sumSubjectAmountByBearParty(
                projectId, version, subjectCode, DomainConstants.BEAR_PARTY_CUSTOMER)));
        BigDecimal occupied = scale2(sumOrZero(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                projectId, subjectCode, DomainConstants.EXPENSE_OCCUPIED_STATUSES)));
        BigDecimal incurred = scale2(sumOrZero(expenseRequestRepository.sumAmountByProjectSubjectAndStatuses(
                projectId, subjectCode, PAID_STATUSES)));
        BigDecimal used = scale2(occupied.add(incurred));
        BigDecimal available = scale2(adjustedBudget.subtract(used));
        BigDecimal overSpent = available.signum() < 0 ? scale2(available.negate()) : ZERO;
        return new BalanceDto(projectId, subjectCode, subject.getSubjectName(),
                version, DomainConstants.versionLabel(version),
                adjustedBudget, baselineCompany, adjustmentTotal, adjustedBudget, customerBaseline,
                occupied, incurred, used, available, overSpent, available.signum() < 0);
    }

    public ProjectBalancesDto projectBalances(String projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在");
        }
        BudgetVersion effective = effectiveVersion(projectId);
        List<Subject> subjects = subjectRepository.findAllByOrderBySubjectCodeAsc();
        if (effective == null) {
            List<Item> zeroItems = subjects.stream()
                    .map(subject -> new Item(subject.getSubjectCode(), subject.getSubjectName(),
                            ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, false))
                    .toList();
            return new ProjectBalancesDto(projectId, null, null, zeroItems);
        }
        int version = effective.getVersion();
        Map<String, BigDecimal> companyBaseline = toSumMap(baselineRepository
                .sumBySubjectAndBearParty(projectId, version, DomainConstants.BEAR_PARTY_COMPANY));
        Map<String, BigDecimal> customerBaseline = toSumMap(baselineRepository
                .sumBySubjectAndBearParty(projectId, version, DomainConstants.BEAR_PARTY_CUSTOMER));
        Map<String, BigDecimal> approvedDelta = toSumMap(adjustmentRepository
                .sumDeltaBySubject(projectId, DomainConstants.ADJUST_APPROVED));
        Map<String, BigDecimal> occupiedMap = toSumMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, DomainConstants.EXPENSE_OCCUPIED_STATUSES));
        Map<String, BigDecimal> incurredMap = toSumMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, PAID_STATUSES));

        List<Item> items = subjects.stream().map(subject -> {
            String code = subject.getSubjectCode();
            BigDecimal baselineCompany = valueOf(companyBaseline, code);
            BigDecimal adjustment = valueOf(approvedDelta, code);
            BigDecimal adjusted = scale2(baselineCompany.add(adjustment));
            BigDecimal customer = valueOf(customerBaseline, code);
            BigDecimal occupied = valueOf(occupiedMap, code);
            BigDecimal incurred = valueOf(incurredMap, code);
            BigDecimal used = scale2(occupied.add(incurred));
            BigDecimal available = scale2(adjusted.subtract(used));
            BigDecimal overSpent = available.signum() < 0 ? scale2(available.negate()) : ZERO;
            return new Item(code, subject.getSubjectName(), adjusted, baselineCompany, adjustment,
                    adjusted, customer, occupied, incurred, used, available, overSpent,
                    available.signum() < 0);
        }).toList();
        return new ProjectBalancesDto(projectId, version,
                DomainConstants.versionLabel(version), items);
    }

    public BalanceDrilldownDto drilldown(String projectId, String subjectCode) {
        BalanceDto balance = getBalance(projectId, subjectCode);
        List<OccupiedItem> occupiedItems = expenseRequestRepository
                .findByProjectIdAndSubjectCodeAndStatusInOrderByCreatedAtDescRequestIdDesc(
                        projectId, subjectCode, DomainConstants.EXPENSE_OCCUPIED_STATUSES)
                .stream()
                .map(this::toOccupiedItem)
                .toList();
        List<IncurredItem> incurredItems = expenseRequestRepository
                .findByProjectIdAndSubjectCodeAndStatusOrderByPaidAtDescRequestIdDesc(
                        projectId, subjectCode, DomainConstants.EXPENSE_PAID)
                .stream()
                .map(this::toIncurredItem)
                .toList();
        return new BalanceDrilldownDto(balance.projectId(), balance.subjectCode(), balance.subjectName(),
                balance.version(), balance.versionLabel(), balance.baseline(), balance.baselineCompany(),
                balance.adjustmentTotal(), balance.adjustedBudget(), balance.customerBaseline(),
                balance.occupied(), balance.incurred(), balance.used(), balance.available(),
                balance.overSpent(), balance.overSpentFlag(), occupiedItems, incurredItems,
                balance.occupied(), balance.incurred());
    }

    private OccupiedItem toOccupiedItem(ExpenseRequest request) {
        return new OccupiedItem(request.getRequestId(), scale2(sumOrZero(request.getAmount())),
                request.getStatus(), request.getApplicant(), request.getDept(),
                request.getCreatedAt(), request.getApprovedAt());
    }

    private IncurredItem toIncurredItem(ExpenseRequest request) {
        return new IncurredItem(request.getRequestId(), scale2(sumOrZero(request.getAmount())),
                request.getStatus(), request.getApplicant(), request.getDept(),
                request.getCreatedAt(), request.getPaidAt());
    }

    private BalanceDto zeroBalance(String projectId, Subject subject, Integer version, String versionLabel) {
        return new BalanceDto(projectId, subject.getSubjectCode(), subject.getSubjectName(),
                version, versionLabel, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, false);
    }

    private BudgetVersion effectiveVersion(String projectId) {
        return versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(projectId,
                        EFFECTIVE_STATUSES)
                .orElse(null);
    }

    private BigDecimal sumOrZero(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private BigDecimal valueOf(Map<String, BigDecimal> sums, String subjectCode) {
        BigDecimal value = sums.get(subjectCode);
        return value == null ? ZERO : scale2(value);
    }

    private BigDecimal scale2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, BigDecimal> toSumMap(List<Object[]> rows) {
        Map<String, BigDecimal> result = new HashMap<>();
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row[1] != null) {
                result.put((String) row[0], (BigDecimal) row[1]);
            }
        }
        return result;
    }
}
