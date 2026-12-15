package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentGroupDto;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentRecordDto;
import com.rdbudget.dto.AdjustmentDtos.ApproveAdjustmentRequest;
import com.rdbudget.dto.AdjustmentDtos.CreateAdjustmentRequest;
import com.rdbudget.dto.AdjustmentDtos.RejectAdjustmentRequest;
import com.rdbudget.entity.BudgetAdjustment;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import com.rdbudget.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class BudgetAdjustmentService {

    private static final List<String> REQUEST_TYPES = List.of(
            DomainConstants.ADJUST_BASELINE, DomainConstants.ADJUST_REQUEST_TRANSFER, DomainConstants.ADJUST_CHANGE);

    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final ReconciliationService reconciliationService;
    private final AppConfigService appConfigService;
    private final AuditService auditService;
    private final SettlementService settlementService;

    public BudgetAdjustmentService(BudgetAdjustmentRepository adjustmentRepository,
                                   ProjectRepository projectRepository,
                                   SubjectRepository subjectRepository,
                                   ReconciliationService reconciliationService,
                                   AppConfigService appConfigService,
                                   AuditService auditService,
                                   SettlementService settlementService) {
        this.adjustmentRepository = adjustmentRepository;
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.reconciliationService = reconciliationService;
        this.appConfigService = appConfigService;
        this.auditService = auditService;
        this.settlementService = settlementService;
    }

    @Transactional
    public AdjustmentGroupDto create(CreateAdjustmentRequest request) {
        String projectId = requireText(request.projectId(), "项目不能为空");
        String adjustType = requireText(request.adjustType(), "调整类型不能为空");
        if (!REQUEST_TYPES.contains(adjustType)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "调整类型不合法");
        }
        Project project = loadProject(projectId);
        settlementService.ensureNotLocked(projectId);
        String reason = normalizeReason(request.reason());
        String evidenceDoc = normalizeEvidence(request.evidenceDoc());
        String operator = CurrentUser.username();
        LocalDateTime now = LocalDateTime.now();

        List<BudgetAdjustment> records;
        if (DomainConstants.ADJUST_REQUEST_TRANSFER.equals(adjustType)) {
            records = buildTransfer(request, projectId, reason, evidenceDoc, operator, now);
        } else {
            records = buildSingle(adjustType, request, projectId, reason, evidenceDoc, operator, now);
        }
        List<BudgetAdjustment> saved = saveGroup(records);
        String entityId = saved.get(0).getPairGroup() != null
                ? saved.get(0).getPairGroup() : String.valueOf(saved.get(0).getAdjustId());
        auditService.log("ADJUST_CREATE", "BUDGET_ADJUSTMENT", entityId, operator,
                auditDetail(saved, DomainConstants.ADJUST_DRAFT, null));
        return toGroup(saved, project);
    }

    @Transactional
    public AdjustmentGroupDto submit(Long adjustId) {
        List<BudgetAdjustment> group = loadGroup(adjustId);
        ensureGroupNotLocked(group);
        ensureStatus(group, DomainConstants.ADJUST_DRAFT, "仅草稿调整可提交审批");
        revalidateAndFreeze(group);
        for (BudgetAdjustment record : group) {
            record.setStatus(DomainConstants.ADJUST_PENDING);
        }
        List<BudgetAdjustment> saved = adjustmentRepository.saveAll(group);
        auditService.log("ADJUST_SUBMIT", "BUDGET_ADJUSTMENT", entityId(saved),
                CurrentUser.username(), auditDetail(saved, DomainConstants.ADJUST_PENDING, null));
        return toGroup(saved, loadProject(saved.get(0).getProjectId()));
    }

    @Transactional
    public AdjustmentGroupDto approve(Long adjustId, ApproveAdjustmentRequest request) {
        List<BudgetAdjustment> group = loadGroup(adjustId);
        ensureGroupNotLocked(group);
        ensureStatus(group, DomainConstants.ADJUST_PENDING, "仅待审批调整可批准");
        validateTransferOnApproval(group);
        String remark = normalizeRemark(request == null ? null : request.remark());
        String approver = CurrentUser.username();
        LocalDateTime now = LocalDateTime.now();
        for (BudgetAdjustment record : group) {
            record.setStatus(DomainConstants.ADJUST_APPROVED);
            record.setApprover(approver);
            record.setApprovedAt(now);
            record.setApprovalRemark(remark);
        }
        List<BudgetAdjustment> saved = adjustmentRepository.saveAll(group);
        auditService.log("ADJUST_APPROVE", "BUDGET_ADJUSTMENT", entityId(saved),
                approver, auditDetail(saved, DomainConstants.ADJUST_APPROVED, remark));
        return toGroup(saved, loadProject(saved.get(0).getProjectId()));
    }

    @Transactional
    public AdjustmentGroupDto reject(Long adjustId, RejectAdjustmentRequest request) {
        List<BudgetAdjustment> group = loadGroup(adjustId);
        ensureGroupNotLocked(group);
        ensureStatus(group, DomainConstants.ADJUST_PENDING, "仅待审批调整可驳回");
        String remark = normalizeRequiredRemark(request == null ? null : request.remark());
        String approver = CurrentUser.username();
        LocalDateTime now = LocalDateTime.now();
        for (BudgetAdjustment record : group) {
            record.setStatus(DomainConstants.ADJUST_REJECTED);
            record.setApprover(approver);
            record.setApprovedAt(now);
            record.setApprovalRemark(remark);
        }
        List<BudgetAdjustment> saved = adjustmentRepository.saveAll(group);
        auditService.log("ADJUST_REJECT", "BUDGET_ADJUSTMENT", entityId(saved),
                approver, auditDetail(saved, DomainConstants.ADJUST_REJECTED, remark));
        return toGroup(saved, loadProject(saved.get(0).getProjectId()));
    }

    public PageResult<AdjustmentRecordDto> search(String projectId, String subjectCode, String operator,
                                                  String adjustType, String status, String from, String to,
                                                  String order, int page, int size) {
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        String operatorFilter = CurrentUser.isApplicantOnly() ? CurrentUser.username() : operator;
        Specification<BudgetAdjustment> spec = (root, query, cb) -> cb.conjunction();
        if (StringUtils.hasText(projectId)) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("projectId"), projectId.trim()));
        }
        if (StringUtils.hasText(subjectCode)) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("subjectCode"), subjectCode.trim()));
        }
        if (StringUtils.hasText(operatorFilter)) {
            String operatorValue = operatorFilter.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("operator"), operatorValue));
        }
        if (StringUtils.hasText(adjustType)) {
            String type = adjustType.trim();
            if (DomainConstants.ADJUST_REQUEST_TRANSFER.equals(type)) {
                List<String> pairTypes = List.of(DomainConstants.ADJUST_TRANSFER_OUT,
                        DomainConstants.ADJUST_TRANSFER_IN);
                spec = spec.and((root, query, cb) -> root.get("adjustType").in(pairTypes));
            } else if (DomainConstants.ADJUST_TYPES.contains(type)) {
                spec = spec.and((root, query, cb) -> cb.equal(root.get("adjustType"), type));
            } else {
                throw BusinessException.badRequest("VALIDATION_ERROR", "调整类型不合法");
            }
        }
        if (StringUtils.hasText(status)) {
            String trimStatus = status.trim();
            if (!DomainConstants.ADJUST_STATUSES.contains(trimStatus)) {
                throw BusinessException.badRequest("VALIDATION_ERROR", "调整状态不合法");
            }
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), trimStatus));
        }
        if (StringUtils.hasText(from)) {
            LocalDate start = parseDate(from, "起始日期格式不正确");
            spec = spec.and((root, query, cb) ->
                    cb.greaterThanOrEqualTo(root.get("operatedAt"), start.atStartOfDay()));
        }
        if (StringUtils.hasText(to)) {
            LocalDate end = parseDate(to, "结束日期格式不正确");
            spec = spec.and((root, query, cb) ->
                    cb.lessThan(root.get("operatedAt"), end.plusDays(1).atStartOfDay()));
        }
        Sort.Direction direction;
        if (!StringUtils.hasText(order) || "desc".equalsIgnoreCase(order.trim())) {
            direction = Sort.Direction.DESC;
        } else if ("asc".equalsIgnoreCase(order.trim())) {
            direction = Sort.Direction.ASC;
        } else {
            throw BusinessException.badRequest("VALIDATION_ERROR", "排序方向不合法");
        }
        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize,
                Sort.by(direction, "operatedAt").and(Sort.by(direction, "adjustId")));
        Page<BudgetAdjustment> result = adjustmentRepository.findAll(spec, pageable);

        Map<String, String> projectNames = loadProjectNames(
                result.getContent().stream().map(BudgetAdjustment::getProjectId).distinct().toList());
        Map<String, String> subjectNames = loadSubjectNames(
                result.getContent().stream().map(BudgetAdjustment::getSubjectCode).distinct().toList());
        List<AdjustmentRecordDto> items = result.getContent().stream()
                .map(record -> toDto(record, projectNames, subjectNames))
                .toList();
        return new PageResult<>(items, result.getTotalElements(), pageNumber, pageSize);
    }

    public AdjustmentGroupDto detail(Long adjustId) {
        List<BudgetAdjustment> group = loadGroup(adjustId);
        if (CurrentUser.isApplicantOnly()) {
            String current = CurrentUser.username();
            if (current == null || !current.equals(group.get(0).getOperator())) {
                throw BusinessException.forbidden("FORBIDDEN", "仅可查看本人的调整记录");
            }
        }
        return toGroup(group, loadProject(group.get(0).getProjectId()));
    }

    private List<BudgetAdjustment> buildSingle(String adjustType, CreateAdjustmentRequest request,
                                               String projectId, String reason, String evidenceDoc,
                                               String operator, LocalDateTime now) {
        String subjectCode = requireText(request.subjectCode(), "科目不能为空");
        Subject subject = requireEnabledSubject(subjectCode);
        if (DomainConstants.ADJUST_CHANGE.equals(adjustType) && evidenceDoc == null) {
            throw BusinessException.badRequest("ADJUST_EVIDENCE_REQUIRED", "预算变更必须填写原因与依据单据");
        }
        BigDecimal delta = request.delta();
        if (delta == null) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "变动额不能为空");
        }
        ensureScale(delta);
        if (delta.signum() == 0) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "变动额不能为 0");
        }
        BigDecimal before = reconciliationService.adjustedBudget(projectId, subject.getSubjectCode());
        BigDecimal after = before.add(delta);
        if (after.signum() < 0) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "调整后金额不能为负");
        }
        BudgetAdjustment record = newRecord(projectId, subject.getSubjectCode(), adjustType,
                before, after, delta, reason, evidenceDoc, operator, now);
        List<BudgetAdjustment> records = new ArrayList<>(1);
        records.add(record);
        return records;
    }

    private List<BudgetAdjustment> buildTransfer(CreateAdjustmentRequest request, String projectId,
                                                 String reason, String evidenceDoc,
                                                 String operator, LocalDateTime now) {
        String fromCode = requireText(request.fromSubjectCode(), "转出科目不能为空");
        String toCode = requireText(request.toSubjectCode(), "转入科目不能为空");
        if (fromCode.equals(toCode)) {
            throw BusinessException.badRequest("TRANSFER_SAME_SUBJECT", "转出与转入科目不能相同");
        }
        requireEnabledSubject(fromCode);
        requireEnabledSubject(toCode);
        BigDecimal amount = request.amount();
        if (amount == null) {
            throw BusinessException.badRequest("TRANSFER_PAIR_INVALID", "调剂必须成对提交且转出与转入金额相等");
        }
        ensureScale(amount);
        if (amount.signum() <= 0) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "调剂金额必须大于 0");
        }
        BigDecimal fromBefore = reconciliationService.adjustedBudget(projectId, fromCode);
        BigDecimal toBefore = reconciliationService.adjustedBudget(projectId, toCode);
        ensureTransferCap(fromBefore, amount);

        BudgetAdjustment out = newRecord(projectId, fromCode, DomainConstants.ADJUST_TRANSFER_OUT,
                fromBefore, fromBefore.subtract(amount), amount.negate(), reason, evidenceDoc, operator, now);
        BudgetAdjustment in = newRecord(projectId, toCode, DomainConstants.ADJUST_TRANSFER_IN,
                toBefore, toBefore.add(amount), amount, reason, evidenceDoc, operator, now);
        List<BudgetAdjustment> records = new ArrayList<>(2);
        records.add(out);
        records.add(in);
        return records;
    }

    private List<BudgetAdjustment> saveGroup(List<BudgetAdjustment> records) {
        if (records.size() == 1) {
            return List.of(adjustmentRepository.save(records.get(0)));
        }
        BudgetAdjustment first = adjustmentRepository.save(records.get(0));
        String pairGroup = "ADJ-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                + "-" + String.format("%06d", first.getAdjustId() % 1_000_000);
        first.setPairGroup(pairGroup);
        records.get(1).setPairGroup(pairGroup);
        first = adjustmentRepository.save(first);
        BudgetAdjustment second = adjustmentRepository.save(records.get(1));
        List<BudgetAdjustment> saved = new ArrayList<>(2);
        saved.add(first);
        saved.add(second);
        return saved;
    }

    private void revalidateAndFreeze(List<BudgetAdjustment> group) {
        BudgetAdjustment first = group.get(0);
        if (first.getPairGroup() == null) {
            if (DomainConstants.ADJUST_CHANGE.equals(first.getAdjustType())
                    && !StringUtils.hasText(first.getEvidenceDoc())) {
                throw BusinessException.badRequest("ADJUST_EVIDENCE_REQUIRED", "预算变更必须填写原因与依据单据");
            }
            BigDecimal before = reconciliationService.adjustedBudget(first.getProjectId(),
                    first.getSubjectCode());
            BigDecimal after = before.add(first.getDelta());
            if (after.signum() < 0) {
                throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "调整后金额不能为负");
            }
            first.setBeforeAmount(before);
            first.setAfterAmount(after);
            return;
        }
        BudgetAdjustment out = requireTransferRecord(group, DomainConstants.ADJUST_TRANSFER_OUT);
        BudgetAdjustment in = requireTransferRecord(group, DomainConstants.ADJUST_TRANSFER_IN);
        BigDecimal amount = out.getDelta().negate();
        if (amount.signum() <= 0 || out.getDelta().add(in.getDelta()).signum() != 0) {
            throw BusinessException.badRequest("TRANSFER_PAIR_INVALID", "调剂必须成对提交且转出与转入金额相等");
        }
        BigDecimal fromBefore = reconciliationService.adjustedBudget(out.getProjectId(),
                out.getSubjectCode());
        BigDecimal toBefore = reconciliationService.adjustedBudget(in.getProjectId(),
                in.getSubjectCode());
        ensureTransferCap(fromBefore, amount);
        out.setBeforeAmount(fromBefore);
        out.setAfterAmount(fromBefore.subtract(amount));
        in.setBeforeAmount(toBefore);
        in.setAfterAmount(toBefore.add(amount));
    }

    private void validateTransferOnApproval(List<BudgetAdjustment> group) {
        if (group.get(0).getPairGroup() == null) {
            return;
        }
        BudgetAdjustment out = requireTransferRecord(group, DomainConstants.ADJUST_TRANSFER_OUT);
        BudgetAdjustment in = requireTransferRecord(group, DomainConstants.ADJUST_TRANSFER_IN);
        BigDecimal amount = out.getDelta().negate();
        if (amount.signum() <= 0 || out.getDelta().add(in.getDelta()).signum() != 0) {
            throw BusinessException.badRequest("TRANSFER_PAIR_INVALID", "调剂必须成对提交且转出与转入金额相等");
        }
        BigDecimal fromBefore = reconciliationService.adjustedBudget(out.getProjectId(),
                out.getSubjectCode());
        ensureTransferCap(fromBefore, amount);
    }

    private void ensureTransferCap(BigDecimal fromAdjustedBudget, BigDecimal amount) {
        BigDecimal capRatio = appConfigService.transferCapRatio();
        BigDecimal cap = fromAdjustedBudget.multiply(capRatio).setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(cap) > 0) {
            throw BusinessException.badRequest("TRANSFER_CAP_EXCEEDED",
                    "转出金额超出调剂上限 " + money(cap));
        }
        if (fromAdjustedBudget.subtract(amount).signum() < 0) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "调整后金额不能为负");
        }
    }

    private BudgetAdjustment requireTransferRecord(List<BudgetAdjustment> group, String adjustType) {
        return group.stream()
                .filter(record -> adjustType.equals(record.getAdjustType()))
                .findFirst()
                .orElseThrow(() -> BusinessException.badRequest("TRANSFER_PAIR_INVALID",
                        "调剂必须成对提交且转出与转入金额相等"));
    }

    private BudgetAdjustment newRecord(String projectId, String subjectCode, String adjustType,
                                       BigDecimal before, BigDecimal after, BigDecimal delta,
                                       String reason, String evidenceDoc, String operator,
                                       LocalDateTime operatedAt) {
        BudgetAdjustment record = new BudgetAdjustment();
        record.setProjectId(projectId);
        record.setSubjectCode(subjectCode);
        record.setAdjustType(adjustType);
        record.setBeforeAmount(before.setScale(2, RoundingMode.HALF_UP));
        record.setAfterAmount(after.setScale(2, RoundingMode.HALF_UP));
        record.setDelta(delta.setScale(2, RoundingMode.HALF_UP));
        record.setReason(reason);
        record.setEvidenceDoc(evidenceDoc);
        record.setStatus(DomainConstants.ADJUST_DRAFT);
        record.setOperator(operator == null ? "anonymous" : operator);
        record.setOperatedAt(operatedAt);
        return record;
    }

    private List<BudgetAdjustment> loadGroup(Long adjustId) {
        BudgetAdjustment record = adjustmentRepository.findById(adjustId)
                .orElseThrow(() -> BusinessException.notFound("ADJUST_NOT_FOUND", "调整记录不存在"));
        if (record.getPairGroup() == null) {
            return List.of(record);
        }
        return adjustmentRepository.findByPairGroupOrderByAdjustIdAsc(record.getPairGroup());
    }

    private void ensureGroupNotLocked(List<BudgetAdjustment> group) {
        List<String> projectIds = group.stream().map(BudgetAdjustment::getProjectId).distinct().toList();
        for (String projectId : projectIds) {
            settlementService.ensureNotLocked(projectId);
        }
    }

    private void ensureStatus(List<BudgetAdjustment> group, String expected, String message) {
        for (BudgetAdjustment record : group) {
            if (!expected.equals(record.getStatus())) {
                throw BusinessException.conflict("INVALID_STATUS_TRANSITION", message);
            }
        }
    }

    private AdjustmentGroupDto toGroup(List<BudgetAdjustment> group, Project project) {
        Map<String, String> projectNames = new HashMap<>();
        projectNames.put(project.getProjectId(), project.getProjectName());
        Map<String, String> subjectNames = loadSubjectNames(
                group.stream().map(BudgetAdjustment::getSubjectCode).distinct().toList());
        List<AdjustmentRecordDto> records = group.stream()
                .map(record -> toDto(record, projectNames, subjectNames))
                .toList();
        BigDecimal totalDelta = group.stream()
                .map(BudgetAdjustment::getDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BudgetAdjustment first = group.get(0);
        return new AdjustmentGroupDto(first.getPairGroup(), first.getProjectId(),
                project.getProjectName(),
                first.getPairGroup() == null ? first.getAdjustType() : DomainConstants.ADJUST_REQUEST_TRANSFER,
                first.getStatus(), totalDelta, records);
    }

    private AdjustmentRecordDto toDto(BudgetAdjustment record, Map<String, String> projectNames,
                                      Map<String, String> subjectNames) {
        return new AdjustmentRecordDto(record.getAdjustId(), record.getProjectId(),
                projectNames.get(record.getProjectId()), record.getSubjectCode(),
                subjectNames.get(record.getSubjectCode()), record.getAdjustType(),
                record.getBeforeAmount(), record.getAfterAmount(), record.getDelta(),
                record.getReason(), record.getEvidenceDoc(), record.getPairGroup(), record.getStatus(),
                record.getOperator(), record.getOperatedAt(), record.getApprover(),
                record.getApprovedAt(), record.getApprovalRemark());
    }

    private Map<String, String> loadProjectNames(List<String> projectIds) {
        return projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getProjectId, Project::getProjectName));
    }

    private Map<String, String> loadSubjectNames(List<String> subjectCodes) {
        return subjectRepository.findAllById(subjectCodes).stream()
                .collect(Collectors.toMap(Subject::getSubjectCode, Subject::getSubjectName));
    }

    private Map<String, Object> auditDetail(List<BudgetAdjustment> group, String status, String remark) {
        List<Long> adjustIds = group.stream().map(BudgetAdjustment::getAdjustId).toList();
        List<String> subjects = group.stream().map(BudgetAdjustment::getSubjectCode).toList();
        BigDecimal delta = group.stream().map(BudgetAdjustment::getDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("adjustIds", adjustIds);
        detail.put("pairGroup", group.get(0).getPairGroup());
        detail.put("projectId", group.get(0).getProjectId());
        detail.put("subjects", subjects);
        detail.put("delta", delta.setScale(2, RoundingMode.HALF_UP));
        detail.put("status", status);
        if (remark != null) {
            detail.put("remark", remark);
        }
        return detail;
    }

    private String entityId(List<BudgetAdjustment> group) {
        String pairGroup = group.get(0).getPairGroup();
        return pairGroup != null ? pairGroup : String.valueOf(group.get(0).getAdjustId());
    }

    private Project loadProject(String projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
    }

    private Subject requireEnabledSubject(String subjectCode) {
        Subject subject = subjectRepository.findById(subjectCode)
                .orElseThrow(() -> BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在"));
        if (!Boolean.TRUE.equals(subject.getEnabled())) {
            throw BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在或已停用");
        }
        return subject;
    }

    private String requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", message);
        }
        return value.trim();
    }

    private String normalizeReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty() || value.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "调整原因必填且不超过 500 字");
        }
        return value;
    }

    private String normalizeEvidence(String evidenceDoc) {
        if (evidenceDoc == null) {
            return null;
        }
        String value = evidenceDoc.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > 255) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "依据单据不超过 255 字");
        }
        return value;
    }

    private String normalizeRemark(String remark) {
        if (!StringUtils.hasText(remark)) {
            return null;
        }
        String value = remark.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "审批意见不超过 500 字");
        }
        return value;
    }

    private String normalizeRequiredRemark(String remark) {
        if (!StringUtils.hasText(remark)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "驳回原因不能为空");
        }
        String value = remark.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "驳回原因不超过 500 字");
        }
        return value;
    }

    private void ensureScale(BigDecimal value) {
        if (value.scale() > 2) {
            throw BusinessException.badRequest("ADJUST_AMOUNT_INVALID", "金额最多两位小数");
        }
    }

    private LocalDate parseDate(String value, String message) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw BusinessException.badRequest("VALIDATION_ERROR", message);
        }
    }

    private String money(BigDecimal value) {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return "¥" + format.format(value);
    }
}
