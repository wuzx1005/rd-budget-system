package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentBaselineDto;
import com.rdbudget.dto.ReconciliationDtos.ReconciliationDto;
import com.rdbudget.dto.ReconciliationDtos.ReconciliationDto.Item;
import com.rdbudget.dto.ReconciliationDtos.ReconciliationDto.Totals;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Project;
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
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ReconciliationService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final BudgetVersionRepository versionRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ExpenseRequestRepository expenseRequestRepository;
    private final AppConfigService appConfigService;

    public ReconciliationService(ProjectRepository projectRepository,
                                 SubjectRepository subjectRepository,
                                 BudgetVersionRepository versionRepository,
                                 BudgetBaselineRepository baselineRepository,
                                 BudgetAdjustmentRepository adjustmentRepository,
                                 ExpenseRequestRepository expenseRequestRepository,
                                 AppConfigService appConfigService) {
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.versionRepository = versionRepository;
        this.baselineRepository = baselineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.expenseRequestRepository = expenseRequestRepository;
        this.appConfigService = appConfigService;
    }

    public AdjustmentBaselineDto adjustmentBaseline(String projectId) {
        Project project = loadProject(projectId);
        BudgetVersion effective = requireEffectiveVersion(projectId);
        Map<String, BigDecimal> companyBaseline = toSumMap(baselineRepository
                .sumBySubjectAndBearParty(projectId, effective.getVersion(), DomainConstants.BEAR_PARTY_COMPANY));
        Map<String, BigDecimal> approvedDelta = toSumMap(adjustmentRepository
                .sumDeltaBySubject(projectId, DomainConstants.ADJUST_APPROVED));
        BigDecimal capRatio = appConfigService.transferCapRatio();

        List<AdjustmentBaselineDto.Item> items = enabledSubjects().stream()
                .map(subject -> {
                    BigDecimal baseline = valueOf(companyBaseline, subject.getSubjectCode());
                    BigDecimal adjusted = scale2(baseline.add(valueOf(approvedDelta, subject.getSubjectCode())));
                    BigDecimal transferCap = adjusted.multiply(capRatio).setScale(2, RoundingMode.HALF_UP);
                    return new AdjustmentBaselineDto.Item(subject.getSubjectCode(), subject.getSubjectName(),
                            baseline, scale2(valueOf(approvedDelta, subject.getSubjectCode())),
                            adjusted, transferCap);
                })
                .toList();

        return new AdjustmentBaselineDto(project.getProjectId(), project.getProjectName(),
                effective.getVersion(), DomainConstants.versionLabel(effective.getVersion()),
                capRatio, items);
    }

    public ReconciliationDto reconciliation(String projectId) {
        Project project = loadProject(projectId);
        BudgetVersion effective = requireEffectiveVersion(projectId);
        int version = effective.getVersion();
        Map<String, BigDecimal> companyBaseline = toSumMap(baselineRepository
                .sumBySubjectAndBearParty(projectId, version, DomainConstants.BEAR_PARTY_COMPANY));
        Map<String, BigDecimal> customerBaseline = toSumMap(baselineRepository
                .sumBySubjectAndBearParty(projectId, version, DomainConstants.BEAR_PARTY_CUSTOMER));
        Map<String, BigDecimal> approvedDelta = toSumMap(adjustmentRepository
                .sumDeltaBySubject(projectId, DomainConstants.ADJUST_APPROVED));
        Map<String, Long> approvedCounts = toCountMap(adjustmentRepository
                .countBySubjectAndStatus(projectId, DomainConstants.ADJUST_APPROVED));
        Map<String, Long> pendingCounts = toCountMap(adjustmentRepository
                .countBySubjectAndStatus(projectId, DomainConstants.ADJUST_PENDING));
        Map<String, BigDecimal> occupiedMap = toSumMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, DomainConstants.EXPENSE_OCCUPIED_STATUSES));
        Map<String, BigDecimal> incurredMap = toSumMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, java.util.List.of(DomainConstants.EXPENSE_PAID)));
        BigDecimal capRatio = appConfigService.transferCapRatio();

        List<Item> items = new ArrayList<>();
        BigDecimal totalCompany = ZERO;
        BigDecimal totalCustomer = ZERO;
        BigDecimal totalAdjustment = ZERO;
        BigDecimal totalOccupied = ZERO;
        BigDecimal totalIncurred = ZERO;
        for (Subject subject : enabledSubjects()) {
            String code = subject.getSubjectCode();
            BigDecimal company = valueOf(companyBaseline, code);
            BigDecimal customer = valueOf(customerBaseline, code);
            BigDecimal adjustment = scale2(valueOf(approvedDelta, code));
            BigDecimal adjusted = scale2(company.add(adjustment));
            BigDecimal occupied = valueOf(occupiedMap, code);
            BigDecimal incurred = valueOf(incurredMap, code);
            BigDecimal balance = scale2(adjusted.subtract(occupied).subtract(incurred));
            long approvedCount = countOf(approvedCounts, code);
            long pendingCount = countOf(pendingCounts, code);
            items.add(new Item(code, subject.getSubjectName(), company, customer,
                    scale2(company.add(customer)), adjustment, adjusted,
                    occupied, incurred, balance, approvedCount, pendingCount,
                    varianceNote(adjustment, approvedCount, pendingCount)));

            totalCompany = totalCompany.add(company);
            totalCustomer = totalCustomer.add(customer);
            totalAdjustment = totalAdjustment.add(adjustment);
            totalOccupied = totalOccupied.add(occupied);
            totalIncurred = totalIncurred.add(incurred);
        }

        BigDecimal adjustedTotal = scale2(totalCompany.add(totalAdjustment));
        BigDecimal balanceTotal = scale2(adjustedTotal.subtract(totalOccupied).subtract(totalIncurred));
        Totals totals = new Totals(scale2(totalCompany), scale2(totalCustomer),
                scale2(totalCompany.add(totalCustomer)), scale2(totalAdjustment),
                adjustedTotal, scale2(totalOccupied), scale2(totalIncurred), balanceTotal);

        return new ReconciliationDto(project.getProjectId(), project.getProjectName(),
                version, DomainConstants.versionLabel(version), capRatio, items, totals);
    }

    public BigDecimal adjustedBudget(String projectId, String subjectCode) {
        BudgetVersion effective = requireEffectiveVersion(projectId);
        BigDecimal baseline = baselineRepository.sumSubjectAmountByBearParty(projectId,
                effective.getVersion(), subjectCode, DomainConstants.BEAR_PARTY_COMPANY);
        BigDecimal approved = adjustmentRepository.sumDeltaBySubjectAndStatus(projectId,
                subjectCode, DomainConstants.ADJUST_APPROVED);
        return scale2(baseline.add(approved));
    }

    public CsvExport exportCsv(String projectId) {
        ReconciliationDto reconciliation = reconciliation(projectId);
        List<String> lines = new ArrayList<>();
        lines.add(String.join(",", List.of("科目编码", "科目名称", "预算基线(公司承担)",
                "客户承担(仅展示)", "调整累计", "占用", "已发生", "余额", "差异说明")));
        for (Item item : reconciliation.items()) {
            lines.add(String.join(",",
                    escape(item.subjectCode()),
                    escape(item.subjectName()),
                    plain(item.baselineCompany()),
                    plain(item.customerBaseline()),
                    plain(item.adjustmentTotal()),
                    plain(item.occupied()),
                    plain(item.incurred()),
                    plain(item.balance()),
                    escape(item.varianceNote())));
        }
        Totals totals = reconciliation.totals();
        lines.add(String.join(",",
                escape("合计"), "",
                plain(totals.baselineCompany()),
                plain(totals.customerBaseline()),
                plain(totals.adjustmentTotal()),
                plain(totals.occupied()),
                plain(totals.incurred()),
                plain(totals.balance()),
                ""));
        String content = "\uFEFF" + String.join("\r\n", lines) + "\r\n";
        String filename = "reconciliation-" + projectId + "-"
                + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".csv";
        return new CsvExport(filename, content.getBytes(StandardCharsets.UTF_8));
    }

    public record CsvExport(String filename, byte[] content) {
    }

    private Project loadProject(String projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
    }

    private BudgetVersion requireEffectiveVersion(String projectId) {
        return versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(projectId,
                        List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN))
                .orElseThrow(() -> BusinessException.conflict("NO_EFFECTIVE_BASELINE",
                        "项目尚无已批准预算，无法调整"));
    }

    private List<Subject> enabledSubjects() {
        return subjectRepository.findByEnabledOrderBySubjectCodeAsc(true);
    }

    private String varianceNote(BigDecimal adjustment, long approvedCount, long pendingCount) {
        if (approvedCount == 0 && pendingCount == 0) {
            return "无调整";
        }
        StringBuilder note = new StringBuilder();
        if (approvedCount > 0) {
            note.append("已批准 ").append(approvedCount)
                    .append(" 笔调整，累计 ").append(signed(adjustment));
        }
        if (pendingCount > 0) {
            if (note.length() > 0) {
                note.append("；");
            }
            note.append("另有 ").append(pendingCount).append(" 笔待审批（不计入）");
        }
        return note.toString();
    }

    private String signed(BigDecimal value) {
        BigDecimal scaled = scale2(value);
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return (scaled.signum() > 0 ? "+" : "") + format.format(scaled);
    }

    private String plain(BigDecimal value) {
        return scale2(value).toPlainString();
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private BigDecimal scale2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal valueOf(Map<String, BigDecimal> sums, String subjectCode) {
        BigDecimal value = sums.get(subjectCode);
        return value == null ? ZERO : scale2(value);
    }

    private long countOf(Map<String, Long> counts, String subjectCode) {
        Long value = counts.get(subjectCode);
        return value == null ? 0L : value;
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

    private Map<String, Long> toCountMap(List<Object[]> rows) {
        Map<String, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            result.put((String) row[0], ((Number) row[1]).longValue());
        }
        return result;
    }
}
