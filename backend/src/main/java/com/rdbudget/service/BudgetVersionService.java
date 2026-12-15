package com.rdbudget.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.BudgetDtos.ApproveRequest;
import com.rdbudget.dto.BudgetDtos.EntryRequest;
import com.rdbudget.dto.BudgetDtos.LineDto;
import com.rdbudget.dto.BudgetDtos.ProjectVersionsDto;
import com.rdbudget.dto.BudgetDtos.ReturnRequest;
import com.rdbudget.dto.BudgetDtos.SaveLinesRequest;
import com.rdbudget.dto.BudgetDtos.VersionDto;
import com.rdbudget.entity.BudgetBaseline;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.AuditLogRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class BudgetVersionService {

    private final BudgetVersionRepository versionRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final SettlementService settlementService;

    public BudgetVersionService(BudgetVersionRepository versionRepository,
                                BudgetBaselineRepository baselineRepository,
                                ProjectRepository projectRepository,
                                SubjectRepository subjectRepository,
                                AuditLogRepository auditLogRepository,
                                AuditService auditService,
                                ObjectMapper objectMapper,
                                SettlementService settlementService) {
        this.versionRepository = versionRepository;
        this.baselineRepository = baselineRepository;
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.settlementService = settlementService;
    }

    public ProjectVersionsDto listVersions(String projectId) {
        Project project = loadProject(projectId);
        List<VersionDto> items = versionRepository.findByProjectIdOrderByVersionDesc(projectId).stream()
                .map(version -> toDto(version, project, null))
                .toList();
        BudgetVersion effective = findEffectiveVersion(projectId).orElse(null);
        return new ProjectVersionsDto(projectId,
                effective == null ? null : effective.getVersion(),
                effective == null ? null : DomainConstants.versionLabel(effective.getVersion()),
                items);
    }

    public VersionDto getVersion(Long id) {
        BudgetVersion version = loadVersion(id);
        Project project = projectRepository.findById(version.getProjectId()).orElse(null);
        return toDto(version, project, loadLineDtos(version));
    }

    public PageResult<VersionDto> listForReview(String status, int page, int size) {
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<BudgetVersion> result = StringUtils.hasText(status)
                ? versionRepository.findByStatus(status, pageable)
                : versionRepository.findAll(pageable);
        Map<String, Project> projects = new HashMap<>();
        List<VersionDto> items = result.getContent().stream()
                .map(version -> toDto(version,
                        projects.computeIfAbsent(version.getProjectId(),
                                projectId -> projectRepository.findById(projectId).orElse(null)),
                        null))
                .toList();
        return new PageResult<>(items, result.getTotalElements(), pageNumber, pageSize);
    }

    @Transactional
    public VersionDto createVersion(String projectId) {
        Project project = loadProject(projectId);
        settlementService.ensureNotLocked(projectId);
        ensureBudgetEligible(project);
        if (versionRepository.existsByProjectIdAndStatusIn(projectId,
                List.of(DomainConstants.BUDGET_DRAFT, DomainConstants.BUDGET_IN_REVIEW))) {
            throw BusinessException.conflict("OPEN_VERSION_EXISTS", "存在未完成的预算版本");
        }
        int nextVersion = versionRepository.findMaxVersion(projectId) + 1;
        LocalDateTime now = LocalDateTime.now();
        BudgetVersion version = new BudgetVersion();
        version.setProjectId(projectId);
        version.setVersion(nextVersion);
        version.setStatus(DomainConstants.BUDGET_DRAFT);
        version.setCreatedAt(now);
        version = versionRepository.save(version);

        BudgetVersion effective = findEffectiveVersion(projectId).orElse(null);
        if (effective != null) {
            List<BudgetBaseline> source = baselineRepository
                    .findByProjectIdAndVersionOrderBySubjectCodeAscPhaseAscMonthAscBearPartyAsc(
                            projectId, effective.getVersion());
            List<BudgetBaseline> copies = new ArrayList<>(source.size());
            for (BudgetBaseline line : source) {
                BudgetBaseline copy = new BudgetBaseline();
                copy.setProjectId(projectId);
                copy.setVersion(nextVersion);
                copy.setSubjectCode(line.getSubjectCode());
                copy.setPhase(line.getPhase());
                copy.setMonth(line.getMonth());
                copy.setBearParty(line.getBearParty());
                copy.setAmount(line.getAmount());
                copy.setStatus(DomainConstants.BUDGET_DRAFT);
                copy.setSource("SNAPSHOT");
                copy.setCreatedAt(now);
                copies.add(copy);
            }
            baselineRepository.saveAll(copies);
        }
        return toDto(version, project, null);
    }

    @Transactional
    public VersionDto saveLines(Long id, SaveLinesRequest request) {
        BudgetVersion version = loadVersion(id);
        settlementService.ensureNotLocked(version.getProjectId());
        if (!DomainConstants.BUDGET_DRAFT.equals(version.getStatus())) {
            throw BusinessException.conflict("VERSION_NOT_EDITABLE", "当前版本不可编辑");
        }
        Project project = loadProject(version.getProjectId());
        ensureBudgetEligible(project);
        if (!request.month().matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "月份格式应为 yyyy-MM");
        }
        if (!DomainConstants.BEAR_PARTIES.contains(request.bearParty())) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "承担方不合法");
        }

        Set<String> dimensions = new HashSet<>();
        List<BudgetBaseline> rows = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (EntryRequest entry : request.entries()) {
            if (!DomainConstants.PHASES.contains(entry.phase())) {
                throw BusinessException.badRequest("VALIDATION_ERROR", "阶段不合法");
            }
            String dimensionKey = entry.subjectCode() + "|" + entry.phase();
            if (!dimensions.add(dimensionKey)) {
                throw BusinessException.badRequest("DUPLICATE_DIMENSION", "存在重复的预算维度");
            }
            if (entry.amount() == null) {
                continue;
            }
            BigDecimal amount = entry.amount();
            if (amount.signum() < 0) {
                throw BusinessException.badRequest("VALIDATION_ERROR", "金额不能为负数");
            }
            if (amount.scale() > 2) {
                throw BusinessException.badRequest("VALIDATION_ERROR", "金额最多两位小数");
            }
            if (!subjectRepository.existsById(entry.subjectCode())) {
                throw BusinessException.badRequest("SUBJECT_NOT_FOUND", "科目不存在：" + entry.subjectCode());
            }
            BudgetBaseline row = new BudgetBaseline();
            row.setProjectId(version.getProjectId());
            row.setVersion(version.getVersion());
            row.setSubjectCode(entry.subjectCode());
            row.setPhase(entry.phase());
            row.setMonth(request.month());
            row.setBearParty(request.bearParty());
            row.setAmount(amount);
            row.setStatus(DomainConstants.BUDGET_DRAFT);
            row.setSource("MANUAL");
            row.setCreatedAt(now);
            rows.add(row);
        }

        baselineRepository.deleteSlice(version.getProjectId(), version.getVersion(),
                request.month(), request.bearParty());
        baselineRepository.saveAll(rows);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("month", request.month());
        detail.put("bearParty", request.bearParty());
        detail.put("lineCount", rows.size());
        auditService.log("BUDGET_SAVE", "BUDGET_VERSION", entityId(version),
                CurrentUser.username(), detail);
        return getVersion(id);
    }

    @Transactional
    public VersionDto submit(Long id) {
        BudgetVersion version = loadVersion(id);
        settlementService.ensureNotLocked(version.getProjectId());
        if (!DomainConstants.BUDGET_DRAFT.equals(version.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅草稿版本可提交会审");
        }
        if (baselineRepository.countLines(version.getProjectId(), version.getVersion()) == 0) {
            throw BusinessException.badRequest("EMPTY_VERSION", "预算明细为空，不能提交会审");
        }
        version.setStatus(DomainConstants.BUDGET_IN_REVIEW);
        versionRepository.save(version);
        baselineRepository.updateStatus(version.getProjectId(), version.getVersion(),
                DomainConstants.BUDGET_IN_REVIEW);
        auditService.log("BUDGET_SUBMIT", "BUDGET_VERSION", entityId(version),
                CurrentUser.username(), null);
        return getVersion(id);
    }

    @Transactional
    public VersionDto approve(Long id, ApproveRequest request) {
        BudgetVersion version = loadVersion(id);
        settlementService.ensureNotLocked(version.getProjectId());
        if (!DomainConstants.BUDGET_IN_REVIEW.equals(version.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅会审中版本可批准");
        }
        String operator = CurrentUser.username();
        LocalDateTime now = LocalDateTime.now();
        for (BudgetVersion previous : versionRepository.findByProjectIdAndStatus(
                version.getProjectId(), DomainConstants.BUDGET_APPROVED)) {
            if (!previous.getId().equals(version.getId())) {
                previous.setStatus(DomainConstants.BUDGET_FROZEN);
                versionRepository.save(previous);
                baselineRepository.updateStatus(previous.getProjectId(), previous.getVersion(),
                        DomainConstants.BUDGET_FROZEN);
            }
        }
        version.setStatus(DomainConstants.BUDGET_APPROVED);
        version.setApprovedBy(operator);
        version.setApprovedAt(now);
        versionRepository.save(version);
        baselineRepository.approveVersion(version.getProjectId(), version.getVersion(),
                DomainConstants.BUDGET_APPROVED, operator, now);

        Map<String, Object> detail = new LinkedHashMap<>();
        if (request != null && StringUtils.hasText(request.remark())) {
            detail.put("remark", request.remark().trim());
        }
        detail.put("version", version.getVersion());
        detail.put("totalAmount", baselineRepository.sumAmount(version.getProjectId(), version.getVersion()));
        auditService.log("BUDGET_APPROVE", "BUDGET_VERSION", entityId(version), operator, detail);
        return getVersion(id);
    }

    @Transactional
    public VersionDto returnToDraft(Long id, ReturnRequest request) {
        BudgetVersion version = loadVersion(id);
        settlementService.ensureNotLocked(version.getProjectId());
        if (!DomainConstants.BUDGET_IN_REVIEW.equals(version.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅会审中版本可驳回");
        }
        version.setStatus(DomainConstants.BUDGET_DRAFT);
        versionRepository.save(version);
        baselineRepository.updateStatus(version.getProjectId(), version.getVersion(),
                DomainConstants.BUDGET_DRAFT);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("remark", request.remark().trim());
        detail.put("version", version.getVersion());
        auditService.log("BUDGET_RETURN", "BUDGET_VERSION", entityId(version),
                CurrentUser.username(), detail);
        return getVersion(id);
    }

    private java.util.Optional<BudgetVersion> findEffectiveVersion(String projectId) {
        return versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(projectId,
                List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN));
    }

    private BudgetVersion loadVersion(Long id) {
        return versionRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("VERSION_NOT_FOUND", "预算版本不存在"));
    }

    private Project loadProject(String projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
    }

    private void ensureBudgetEligible(Project project) {
        if (!DomainConstants.isBudgetEligible(project.getStatus())) {
            throw BusinessException.badRequest("PROJECT_NOT_INITIATED", "项目未立项");
        }
    }

    private String entityId(BudgetVersion version) {
        return version.getProjectId() + "#" + version.getVersion();
    }

    private VersionDto toDto(BudgetVersion version, Project project, List<LineDto> lines) {
        return new VersionDto(
                version.getId(),
                version.getProjectId(),
                project == null ? null : project.getProjectName(),
                version.getVersion(),
                DomainConstants.versionLabel(version.getVersion()),
                version.getStatus(),
                baselineRepository.sumAmount(version.getProjectId(), version.getVersion()),
                baselineRepository.countLines(version.getProjectId(), version.getVersion()),
                version.getApprovedBy(),
                version.getApprovedAt(),
                version.getCreatedAt(),
                lastReturnRemark(version),
                lines);
    }

    private List<LineDto> loadLineDtos(BudgetVersion version) {
        List<BudgetBaseline> rows = baselineRepository
                .findByProjectIdAndVersionOrderBySubjectCodeAscPhaseAscMonthAscBearPartyAsc(
                        version.getProjectId(), version.getVersion());
        Map<String, String> subjectNames = subjectRepository.findAllById(
                        rows.stream().map(BudgetBaseline::getSubjectCode).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Subject::getSubjectCode, Subject::getSubjectName,
                        (a, b) -> a, HashMap::new));
        return rows.stream().map(row -> new LineDto(row.getBudgetId(), row.getSubjectCode(),
                subjectNames.get(row.getSubjectCode()), row.getPhase(), row.getMonth(),
                row.getBearParty(), row.getAmount())).toList();
    }

    private String lastReturnRemark(BudgetVersion version) {
        return auditLogRepository
                .findTopByActionAndEntityTypeAndEntityIdOrderByIdDesc(
                        "BUDGET_RETURN", "BUDGET_VERSION", entityId(version))
                .map(entry -> {
                    try {
                        JsonNode node = objectMapper.readTree(entry.getDetailJson());
                        return node != null && node.hasNonNull("remark") ? node.get("remark").asText() : null;
                    } catch (Exception ex) {
                        return null;
                    }
                })
                .orElse(null);
    }
}
