package com.rdbudget.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ProjectDtos;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.SettlementDtos.EwpProjectDto;
import com.rdbudget.dto.SettlementDtos.EwpProjectsDto;
import com.rdbudget.dto.SettlementDtos.ReopenSettlementRequest;
import com.rdbudget.dto.SettlementDtos.SettlementDetailDto;
import com.rdbudget.dto.SettlementDtos.SettlementDetailItem;
import com.rdbudget.dto.SettlementDtos.SettlementSummaryDto;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Settlement;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SettlementRepository;
import com.rdbudget.repository.SubjectRepository;
import com.rdbudget.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class SettlementService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final List<String> EFFECTIVE_STATUSES =
            List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN);
    private static final List<String> PAID_STATUSES = List.of(DomainConstants.EXPENSE_PAID);
    private static final List<String> EWP_LIST_STATUSES = List.of(
            DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT, DomainConstants.PROJECT_STATUS_SETTLED);

    private final ProjectRepository projectRepository;
    private final SettlementRepository settlementRepository;
    private final BudgetVersionRepository versionRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ExpenseRequestRepository expenseRequestRepository;
    private final SubjectRepository subjectRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public SettlementService(ProjectRepository projectRepository,
                             SettlementRepository settlementRepository,
                             BudgetVersionRepository versionRepository,
                             BudgetBaselineRepository baselineRepository,
                             BudgetAdjustmentRepository adjustmentRepository,
                             ExpenseRequestRepository expenseRequestRepository,
                             SubjectRepository subjectRepository,
                             AuditService auditService,
                             ObjectMapper objectMapper) {
        this.projectRepository = projectRepository;
        this.settlementRepository = settlementRepository;
        this.versionRepository = versionRepository;
        this.baselineRepository = baselineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.expenseRequestRepository = expenseRequestRepository;
        this.subjectRepository = subjectRepository;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public void ensureNotLocked(String projectId) {
        if (!StringUtils.hasText(projectId)) {
            return;
        }
        projectRepository.findById(projectId).ifPresent(project -> {
            if (DomainConstants.isSettlementLocked(project.getStatus())) {
                throw BusinessException.conflict("SETTLEMENT_LOCKED", "项目已锁定结算，需先重开结算");
            }
        });
    }

    public EwpProjectsDto listEwpProjects() {
        List<Project> projects = projectRepository.findByCurrentNodeOrStatusInOrderByProjectIdAsc(
                "EWP", EWP_LIST_STATUSES);
        Map<String, Settlement> latestByProject = loadLatestSettlements(
                projects.stream().map(Project::getProjectId).distinct().toList());
        List<EwpProjectDto> items = projects.stream().map(project -> {
            Settlement latest = latestByProject.get(project.getProjectId());
            return new EwpProjectDto(project.getProjectId(), project.getProjectName(),
                    project.getCurrentNode(), project.getStatus(),
                    latest == null ? null : latest.getSettlementId(),
                    latest == null ? null : latest.getCreatedAt(),
                    latest == null ? null : scale2(latest.getBalance()));
        }).toList();
        return new EwpProjectsDto(items);
    }

    @Transactional
    public ProjectDto markPendingSettlement(String projectId) {
        Project project = projectRepository.findByProjectIdForUpdate(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
        if (!"EWP".equals(project.getCurrentNode())) {
            throw BusinessException.conflict("EWP_REQUIRED", "仅当前节点为 EWP 的项目可标记待结算");
        }
        String fromStatus = project.getStatus();
        if (!DomainConstants.SETTLEMENT_MARKABLE_STATUSES.contains(fromStatus)) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅进行中的项目可标记待结算");
        }
        project.setStatus(DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT);
        project.setUpdatedAt(LocalDateTime.now());
        projectRepository.save(project);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("projectId", projectId);
        detail.put("fromStatus", fromStatus);
        detail.put("toStatus", DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT);
        detail.put("currentNode", "EWP");
        auditService.log(DomainConstants.AUDIT_SETTLEMENT_PENDING, "PROJECT", projectId,
                CurrentUser.username(), detail);
        return ProjectDtos.toDto(project);
    }

    @Transactional
    public SettlementDetailDto createSettlement(String projectId) {
        Project project = projectRepository.findByProjectIdForUpdate(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
        if (!DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT.equals(project.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅待结算项目可生成结算单");
        }
        if (!"EWP".equals(project.getCurrentNode())) {
            throw BusinessException.conflict("EWP_REQUIRED", "仅当前节点为 EWP 的项目可生成结算单");
        }

        BudgetVersion effective = versionRepository
                .findFirstByProjectIdAndStatusInOrderByVersionDesc(projectId, EFFECTIVE_STATUSES)
                .orElse(null);
        Map<String, BigDecimal> baselineMap = effective == null
                ? new HashMap<>()
                : toSubjectMap(baselineRepository.sumBySubjectAndBearParty(
                        projectId, effective.getVersion(), DomainConstants.BEAR_PARTY_COMPANY));
        Map<String, BigDecimal> adjustmentMap = toSubjectMap(adjustmentRepository
                .sumDeltaBySubject(projectId, DomainConstants.ADJUST_APPROVED));
        Map<String, BigDecimal> occupiedMap = toSubjectMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, DomainConstants.EXPENSE_OCCUPIED_STATUSES));
        Map<String, BigDecimal> actualMap = toSubjectMap(expenseRequestRepository
                .sumBySubjectAndStatuses(projectId, PAID_STATUSES));

        BigDecimal budgetTotal = sumValues(baselineMap);
        BigDecimal adjustmentTotal = sumValues(adjustmentMap);
        BigDecimal actualTotal = sumValues(actualMap);
        BigDecimal balance = scale2(budgetTotal.add(adjustmentTotal).subtract(actualTotal));

        List<Subject> subjects = subjectRepository.findAllByOrderBySubjectCodeAsc();
        List<SettlementDetailItem> details = subjects.stream().map(subject -> {
            String code = subject.getSubjectCode();
            BigDecimal budgetAmount = scale2(baselineMap.get(code));
            BigDecimal adjustment = scale2(adjustmentMap.get(code));
            BigDecimal adjusted = scale2(budgetAmount.add(adjustment));
            BigDecimal occupied = scale2(occupiedMap.get(code));
            BigDecimal actual = scale2(actualMap.get(code));
            BigDecimal subjectBalance = scale2(adjusted.subtract(actual));
            return new SettlementDetailItem(code, subject.getSubjectName(), budgetAmount,
                    adjustment, adjusted, occupied, actual, subjectBalance);
        }).toList();

        String detailJson;
        try {
            detailJson = objectMapper.writeValueAsString(details);
        } catch (Exception ex) {
            throw new IllegalStateException("序列化结算明细失败", ex);
        }

        LocalDateTime now = LocalDateTime.now();
        Settlement settlement = new Settlement();
        settlement.setProjectId(projectId);
        settlement.setBudgetTotal(budgetTotal);
        settlement.setAdjustmentTotal(adjustmentTotal);
        settlement.setActualTotal(actualTotal);
        settlement.setBalance(balance);
        settlement.setDetailJson(detailJson);
        settlement.setCreatedBy(CurrentUser.username());
        settlement.setCreatedAt(now);
        settlement = settlementRepository.save(settlement);

        project.setStatus(DomainConstants.PROJECT_STATUS_SETTLED);
        project.setUpdatedAt(now);
        projectRepository.save(project);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("settlementId", settlement.getSettlementId());
        detail.put("projectId", projectId);
        detail.put("budgetTotal", budgetTotal);
        detail.put("adjustmentTotal", adjustmentTotal);
        detail.put("actualTotal", actualTotal);
        detail.put("balance", balance);
        detail.put("fromStatus", DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT);
        detail.put("toStatus", DomainConstants.PROJECT_STATUS_SETTLED);
        auditService.log(DomainConstants.AUDIT_SETTLEMENT_CREATE, "SETTLEMENT",
                String.valueOf(settlement.getSettlementId()), CurrentUser.username(), detail);

        return toDetailDto(settlement, project, true, details);
    }

    public PageResult<SettlementSummaryDto> listSettlements(String projectId, int page, int size) {
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize,
                Sort.by(Sort.Direction.DESC, "createdAt")
                        .and(Sort.by(Sort.Direction.DESC, "settlementId")));
        Page<Settlement> result = StringUtils.hasText(projectId)
                ? settlementRepository.findByProjectId(projectId.trim(), pageable)
                : settlementRepository.findAll(pageable);

        List<String> projectIds = result.getContent().stream()
                .map(Settlement::getProjectId).distinct().toList();
        Map<String, Project> projects = new HashMap<>();
        projectRepository.findAllById(projectIds).forEach(project -> projects.put(project.getProjectId(), project));
        Map<String, Settlement> latestByProject = loadLatestSettlements(projectIds);

        List<SettlementSummaryDto> items = result.getContent().stream().map(settlement -> {
            Project project = projects.get(settlement.getProjectId());
            Settlement latest = latestByProject.get(settlement.getProjectId());
            boolean effective = project != null
                    && DomainConstants.PROJECT_STATUS_SETTLED.equals(project.getStatus())
                    && latest != null
                    && Objects.equals(latest.getSettlementId(), settlement.getSettlementId());
            return toSummaryDto(settlement, project, effective);
        }).toList();
        return new PageResult<>(items, result.getTotalElements(), pageNumber, pageSize);
    }

    public SettlementDetailDto getSettlement(Long settlementId) {
        Settlement settlement = settlementRepository.findById(settlementId)
                .orElseThrow(() -> BusinessException.notFound("SETTLEMENT_NOT_FOUND", "结算单不存在"));
        Project project = projectRepository.findById(settlement.getProjectId()).orElse(null);
        boolean effective = project != null
                && DomainConstants.PROJECT_STATUS_SETTLED.equals(project.getStatus())
                && isLatestSettlement(settlement);
        return toDetailDto(settlement, project, effective, parseDetails(settlement.getDetailJson()));
    }

    @Transactional
    public SettlementDetailDto reopenSettlement(Long settlementId, ReopenSettlementRequest request) {
        String remark = normalizeRemark(request == null ? null : request.remark());
        Settlement settlement = settlementRepository.findById(settlementId)
                .orElseThrow(() -> BusinessException.notFound("SETTLEMENT_NOT_FOUND", "结算单不存在"));
        Project project = projectRepository.findByProjectIdForUpdate(settlement.getProjectId())
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
        if (!DomainConstants.PROJECT_STATUS_SETTLED.equals(project.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅已结算项目可重开结算");
        }
        if (!isLatestSettlement(settlement)) {
            throw BusinessException.conflict("SETTLEMENT_NOT_ACTIVE", "仅当前生效结算单可重开");
        }
        project.setStatus(DomainConstants.PROJECT_STATUS_IN_PROGRESS);
        project.setUpdatedAt(LocalDateTime.now());
        projectRepository.save(project);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("settlementId", settlement.getSettlementId());
        detail.put("projectId", settlement.getProjectId());
        detail.put("fromStatus", DomainConstants.PROJECT_STATUS_SETTLED);
        detail.put("toStatus", DomainConstants.PROJECT_STATUS_IN_PROGRESS);
        detail.put("remark", remark);
        detail.put("budgetTotal", scale2(settlement.getBudgetTotal()));
        detail.put("adjustmentTotal", scale2(settlement.getAdjustmentTotal()));
        detail.put("actualTotal", scale2(settlement.getActualTotal()));
        detail.put("balance", scale2(settlement.getBalance()));
        auditService.log(DomainConstants.AUDIT_SETTLEMENT_REOPEN, "SETTLEMENT",
                String.valueOf(settlementId), CurrentUser.username(), detail);

        return toDetailDto(settlement, project, false, parseDetails(settlement.getDetailJson()));
    }

    private boolean isLatestSettlement(Settlement settlement) {
        return settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc(settlement.getProjectId())
                .map(latest -> Objects.equals(latest.getSettlementId(), settlement.getSettlementId()))
                .orElse(false);
    }

    private Map<String, Settlement> loadLatestSettlements(List<String> projectIds) {
        Map<String, Settlement> latest = new HashMap<>();
        if (projectIds == null || projectIds.isEmpty()) {
            return latest;
        }
        for (Settlement settlement : settlementRepository
                .findByProjectIdInOrderBySettlementIdDesc(projectIds)) {
            latest.putIfAbsent(settlement.getProjectId(), settlement);
        }
        return latest;
    }

    private SettlementSummaryDto toSummaryDto(Settlement settlement, Project project, boolean effective) {
        String projectStatus = project == null ? null : project.getStatus();
        return new SettlementSummaryDto(settlement.getSettlementId(), settlement.getProjectId(),
                project == null ? null : project.getProjectName(),
                scale2(settlement.getBudgetTotal()), scale2(settlement.getAdjustmentTotal()),
                scale2(settlement.getBudgetTotal().add(settlement.getAdjustmentTotal())),
                scale2(settlement.getActualTotal()), scale2(settlement.getBalance()),
                settlement.getCreatedBy(), settlement.getCreatedAt(), projectStatus, effective);
    }

    private SettlementDetailDto toDetailDto(Settlement settlement, Project project, boolean effective,
                                            List<SettlementDetailItem> details) {
        String projectStatus = project == null ? null : project.getStatus();
        return new SettlementDetailDto(settlement.getSettlementId(), settlement.getProjectId(),
                project == null ? null : project.getProjectName(),
                scale2(settlement.getBudgetTotal()), scale2(settlement.getAdjustmentTotal()),
                scale2(settlement.getBudgetTotal().add(settlement.getAdjustmentTotal())),
                scale2(settlement.getActualTotal()), scale2(settlement.getBalance()),
                settlement.getCreatedBy(), settlement.getCreatedAt(), projectStatus, effective, details);
    }

    private List<SettlementDetailItem> parseDetails(String detailJson) {
        if (!StringUtils.hasText(detailJson)) {
            return List.of();
        }
        try {
            List<SettlementDetailItem> parsed = objectMapper.readValue(detailJson,
                    new TypeReference<List<SettlementDetailItem>>() {
                    });
            List<SettlementDetailItem> result = new ArrayList<>(parsed.size());
            for (SettlementDetailItem item : parsed) {
                result.add(new SettlementDetailItem(item.subjectCode(), item.subjectName(),
                        scale2(item.budgetAmount()), scale2(item.adjustmentTotal()),
                        scale2(item.adjustedBudget()), scale2(item.occupied()),
                        scale2(item.actualTotal()), scale2(item.balance())));
            }
            return result;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String normalizeRemark(String remark) {
        if (remark == null) {
            return null;
        }
        String value = remark.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "重开说明不超过 500 字");
        }
        return value;
    }

    private Map<String, BigDecimal> toSubjectMap(List<Object[]> rows) {
        Map<String, BigDecimal> result = new HashMap<>();
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            result.put((String) row[0], toBigDecimal(row[1]));
        }
        return result;
    }

    private BigDecimal sumValues(Map<String, BigDecimal> values) {
        BigDecimal total = ZERO;
        for (BigDecimal value : values.values()) {
            total = scale2(total.add(scale2(value)));
        }
        return total;
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return ZERO;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(value.toString());
    }

    private BigDecimal scale2(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }
}
