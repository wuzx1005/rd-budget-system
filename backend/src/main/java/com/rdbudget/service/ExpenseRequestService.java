package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.dto.ExpenseDtos.ExpenseDetailDto;
import com.rdbudget.dto.ExpenseDtos.ExpenseRemarkRequest;
import com.rdbudget.dto.ExpenseDtos.ExpenseRequestDto;
import com.rdbudget.dto.ExpenseDtos.ExpenseRequestPayload;
import com.rdbudget.entity.ExpenseRequest;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BalanceLockRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import com.rdbudget.security.CurrentUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ExpenseRequestService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000000");

    private final ExpenseRequestRepository expenseRequestRepository;
    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final BalanceLockRepository balanceLockRepository;
    private final BalanceService balanceService;
    private final AppConfigService appConfigService;
    private final AuditService auditService;

    @PersistenceContext
    private EntityManager entityManager;

    public ExpenseRequestService(ExpenseRequestRepository expenseRequestRepository,
                                 ProjectRepository projectRepository,
                                 SubjectRepository subjectRepository,
                                 BalanceLockRepository balanceLockRepository,
                                 BalanceService balanceService,
                                 AppConfigService appConfigService,
                                 AuditService auditService) {
        this.expenseRequestRepository = expenseRequestRepository;
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.balanceLockRepository = balanceLockRepository;
        this.balanceService = balanceService;
        this.appConfigService = appConfigService;
        this.auditService = auditService;
    }

    @Transactional
    public ExpenseRequestDto create(ExpenseRequestPayload payload) {
        Validated validated = validatePayload(payload);
        String applicant = currentOperator();
        LocalDateTime now = LocalDateTime.now();
        ExpenseRequest request = new ExpenseRequest();
        request.setProjectId(validated.projectId());
        request.setSubjectCode(validated.subjectCode());
        request.setAmount(validated.amount());
        request.setApplicant(applicant);
        request.setDept(validated.dept());
        request.setStatus(DomainConstants.EXPENSE_DRAFT);
        request.setInsufficientFlag(false);
        request.setRemark(validated.remark());
        request.setCreatedAt(now);
        ExpenseRequest saved = expenseRequestRepository.save(request);
        auditService.log("EXPENSE_CREATE", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                applicant, auditDetail(saved));
        return toDto(saved, validated.projectName(), validated.subjectName());
    }

    @Transactional
    public ExpenseDetailDto update(Long requestId, ExpenseRequestPayload payload) {
        ExpenseRequest request = loadRequest(requestId);
        ensureOwnerOrAdmin(request);
        if (!DomainConstants.EXPENSE_DRAFT.equals(request.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅草稿申请可修改");
        }
        Validated validated = validatePayload(payload);
        request.setProjectId(validated.projectId());
        request.setSubjectCode(validated.subjectCode());
        request.setAmount(validated.amount());
        request.setDept(validated.dept());
        request.setRemark(validated.remark());
        ExpenseRequest saved = expenseRequestRepository.save(request);
        auditService.log("EXPENSE_UPDATE", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                currentOperator(), auditDetail(saved));
        return toDetail(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExpenseDetailDto submit(Long requestId) {
        ExpenseRequest request = loadRequest(requestId);
        ensureOwnerOrAdmin(request);
        acquireBalanceLock(request);
        ensureOwnerOrAdmin(request);
        if (!DomainConstants.EXPENSE_DRAFT.equals(request.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅草稿申请可提交审核");
        }
        BalanceDto balance = balanceService.getBalance(request.getProjectId(), request.getSubjectCode());
        BigDecimal available = scale2(balance.available());
        BigDecimal gap = gapOf(request.getAmount(), available);
        boolean hardBlock = appConfigService.hardBlockEnabled();
        if (gap.signum() > 0 && hardBlock) {
            throw BusinessException.conflict("BALANCE_INSUFFICIENT",
                    "科目余额不足，缺口 " + money(gap) + "（硬拦截已开启）");
        }
        request.setStatus(DomainConstants.EXPENSE_PENDING);
        request.setInsufficientFlag(gap.signum() > 0);
        ExpenseRequest saved = expenseRequestRepository.save(request);
        Map<String, Object> detail = auditDetail(saved);
        detail.put("gap", gap);
        detail.put("availableBefore", available);
        detail.put("hardBlockEnabled", hardBlock);
        detail.put("insufficientFlag", gap.signum() > 0);
        auditService.log("EXPENSE_SUBMIT", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                currentOperator(), detail);
        return toDetail(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExpenseDetailDto approve(Long requestId, ExpenseRemarkRequest payload) {
        ExpenseRequest request = loadRequest(requestId);
        acquireBalanceLock(request);
        if (!DomainConstants.EXPENSE_PENDING.equals(request.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅提交待审的申请可批准");
        }
        String remark = normalizeOptionalRemark(payload == null ? null : payload.remark());
        String operator = currentOperator();
        LocalDateTime now = LocalDateTime.now();
        request.setStatus(DomainConstants.EXPENSE_OCCUPIED);
        request.setApprover(operator);
        request.setApprovedAt(now);
        request.setApprovalRemark(remark);
        ExpenseRequest saved = expenseRequestRepository.save(request);
        Map<String, Object> detail = auditDetail(saved);
        detail.put("remark", remark);
        auditService.log("EXPENSE_APPROVE", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                operator, detail);
        return toDetail(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExpenseDetailDto reject(Long requestId, ExpenseRemarkRequest payload) {
        ExpenseRequest request = loadRequest(requestId);
        acquireBalanceLock(request);
        if (!DomainConstants.EXPENSE_PENDING.equals(request.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅提交待审的申请可驳回");
        }
        String remark = requireRejectRemark(payload == null ? null : payload.remark());
        String operator = currentOperator();
        LocalDateTime now = LocalDateTime.now();
        request.setStatus(DomainConstants.EXPENSE_REJECTED);
        request.setApprover(operator);
        request.setApprovedAt(now);
        request.setApprovalRemark(remark);
        ExpenseRequest saved = expenseRequestRepository.save(request);
        Map<String, Object> detail = auditDetail(saved);
        detail.put("remark", remark);
        auditService.log("EXPENSE_REJECT", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                operator, detail);
        return toDetail(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExpenseDetailDto voidRequest(Long requestId, ExpenseRemarkRequest payload) {
        ExpenseRequest request = loadRequest(requestId);
        ensureOwnerOrAdmin(request);
        acquireBalanceLock(request);
        ensureOwnerOrAdmin(request);
        String status = request.getStatus();
        boolean allowed = DomainConstants.EXPENSE_DRAFT.equals(status)
                || DomainConstants.EXPENSE_PENDING.equals(status)
                || DomainConstants.EXPENSE_OCCUPIED.equals(status);
        if (!allowed) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "当前状态不允许作废");
        }
        String remark = normalizeOptionalRemark(payload == null ? null : payload.remark());
        request.setStatus(DomainConstants.EXPENSE_VOIDED);
        if (remark != null) {
            request.setApprovalRemark(remark);
        }
        ExpenseRequest saved = expenseRequestRepository.save(request);
        Map<String, Object> detail = auditDetail(saved);
        detail.put("remark", remark);
        auditService.log("EXPENSE_VOID", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                currentOperator(), detail);
        return toDetail(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ExpenseDetailDto pay(Long requestId, ExpenseRemarkRequest payload) {
        ExpenseRequest request = loadRequest(requestId);
        acquireBalanceLock(request);
        if (!DomainConstants.EXPENSE_OCCUPIED.equals(request.getStatus())) {
            throw BusinessException.conflict("INVALID_STATUS_TRANSITION", "仅审批通过占用的申请可支付核销");
        }
        String remark = normalizeOptionalRemark(payload == null ? null : payload.remark());
        String operator = currentOperator();
        LocalDateTime now = LocalDateTime.now();
        request.setStatus(DomainConstants.EXPENSE_PAID);
        request.setPaidAt(now);
        request.setPaidBy(operator);
        if (remark != null) {
            request.setApprovalRemark(remark);
        }
        ExpenseRequest saved = expenseRequestRepository.save(request);
        Map<String, Object> detail = auditDetail(saved);
        detail.put("remark", remark);
        auditService.log("EXPENSE_PAY", "EXPENSE_REQUEST", String.valueOf(saved.getRequestId()),
                operator, detail);
        return toDetail(saved);
    }

    public PageResult<ExpenseRequestDto> search(String projectId, String subjectCode, String status,
                                                String applicant, String from, String to,
                                                int page, int size) {
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        Specification<ExpenseRequest> spec = (root, query, cb) -> cb.conjunction();
        if (StringUtils.hasText(projectId)) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("projectId"), projectId.trim()));
        }
        if (StringUtils.hasText(subjectCode)) {
            String code = subjectCode.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("subjectCode"), code));
        }
        if (StringUtils.hasText(status)) {
            String trimStatus = status.trim();
            if (!DomainConstants.EXPENSE_STATUSES.contains(trimStatus)) {
                throw BusinessException.badRequest("VALIDATION_ERROR", "申请状态不合法");
            }
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), trimStatus));
        }
        String applicantFilter = applicant;
        if (CurrentUser.isApplicantOnly()) {
            applicantFilter = CurrentUser.username();
        }
        if (StringUtils.hasText(applicantFilter)) {
            String applicantValue = applicantFilter.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("applicant"), applicantValue));
        }
        if (StringUtils.hasText(from)) {
            LocalDate start = parseDate(from, "起始日期格式不正确");
            spec = spec.and((root, query, cb) ->
                    cb.greaterThanOrEqualTo(root.get("createdAt"), start.atStartOfDay()));
        }
        if (StringUtils.hasText(to)) {
            LocalDate end = parseDate(to, "结束日期格式不正确");
            spec = spec.and((root, query, cb) ->
                    cb.lessThan(root.get("createdAt"), end.plusDays(1).atStartOfDay()));
        }
        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "requestId")));
        Page<ExpenseRequest> result = expenseRequestRepository.findAll(spec, pageable);
        Map<String, String> projectNames = loadProjectNames(
                result.getContent().stream().map(ExpenseRequest::getProjectId).distinct().toList());
        Map<String, String> subjectNames = loadSubjectNames(
                result.getContent().stream().map(ExpenseRequest::getSubjectCode).distinct().toList());
        List<ExpenseRequestDto> items = result.getContent().stream()
                .map(request -> toDto(request, projectNames.get(request.getProjectId()),
                        subjectNames.get(request.getSubjectCode())))
                .toList();
        return new PageResult<>(items, result.getTotalElements(), pageNumber, pageSize);
    }

    public ExpenseDetailDto detail(Long requestId) {
        ExpenseRequest request = loadRequest(requestId);
        ensureOwnerOrAdmin(request);
        return toDetail(request);
    }

    private void acquireBalanceLock(ExpenseRequest request) {
        balanceLockRepository.ensureLockRow(request.getProjectId(), request.getSubjectCode());
        balanceLockRepository.lockForUpdate(request.getProjectId(), request.getSubjectCode());
        if (entityManager != null && entityManager.contains(request)) {
            entityManager.refresh(request);
        }
    }

    private Validated validatePayload(ExpenseRequestPayload payload) {
        if (payload == null) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "请求内容不能为空");
        }
        String projectId = requireText(payload.projectId(), "项目不能为空");
        String subjectCode = requireText(payload.subjectCode(), "科目不能为空");
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
        Subject subject = subjectRepository.findById(subjectCode)
                .orElseThrow(() -> BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在"));
        if (!Boolean.TRUE.equals(subject.getEnabled())) {
            throw BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在或已停用");
        }
        BigDecimal amount = validateAmount(payload.amount());
        String dept = requireText(payload.dept(), "部门不能为空");
        if (dept.length() > 50) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "部门不超过 50 字");
        }
        String remark = payload.remark() == null ? null : payload.remark().trim();
        if (remark != null && remark.isEmpty()) {
            remark = null;
        }
        if (remark != null && remark.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "备注不超过 500 字");
        }
        return new Validated(projectId, project.getProjectName(), subjectCode,
                subject.getSubjectName(), amount, dept, remark);
    }

    private BigDecimal validateAmount(BigDecimal amount) {
        if (amount == null) {
            throw BusinessException.badRequest("EXPENSE_AMOUNT_INVALID", "申请金额不能为空");
        }
        if (amount.scale() > 2) {
            throw BusinessException.badRequest("EXPENSE_AMOUNT_INVALID", "金额最多两位小数");
        }
        if (amount.signum() <= 0) {
            throw BusinessException.badRequest("EXPENSE_AMOUNT_INVALID", "申请金额必须大于 0");
        }
        if (amount.abs().compareTo(MAX_AMOUNT) >= 0) {
            throw BusinessException.badRequest("EXPENSE_AMOUNT_INVALID", "金额超出允许范围");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private String requireRejectRemark(String remark) {
        if (!StringUtils.hasText(remark)) {
            throw BusinessException.badRequest("EXPENSE_REMARK_REQUIRED", "驳回原因不能为空");
        }
        String value = remark.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("EXPENSE_REMARK_REQUIRED", "驳回原因不超过 500 字");
        }
        return value;
    }

    private String normalizeOptionalRemark(String remark) {
        if (!StringUtils.hasText(remark)) {
            return null;
        }
        String value = remark.trim();
        if (value.length() > 500) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "审批意见不超过 500 字");
        }
        return value;
    }

    private ExpenseRequest loadRequest(Long requestId) {
        return expenseRequestRepository.findById(requestId)
                .orElseThrow(() -> BusinessException.notFound("EXPENSE_NOT_FOUND", "费用申请不存在"));
    }

    private void ensureOwnerOrAdmin(ExpenseRequest request) {
        if (CurrentUser.isApplicantOnly()) {
            String current = CurrentUser.username();
            if (current == null || !current.equals(request.getApplicant())) {
                throw BusinessException.forbidden("FORBIDDEN", "仅可操作本人的费用申请");
            }
        }
    }

    private ExpenseRequestDto toDto(ExpenseRequest request, String projectName, String subjectName) {
        boolean insufficient = Boolean.TRUE.equals(request.getInsufficientFlag());
        return new ExpenseRequestDto(request.getRequestId(), request.getProjectId(), projectName,
                request.getSubjectCode(), subjectName, scale2(request.getAmount()),
                request.getApplicant(), request.getDept(), request.getStatus(), insufficient,
                insufficient ? DomainConstants.EXPENSE_INSUFFICIENT_LABEL : null,
                request.getRemark(), request.getCreatedAt(), request.getApprovedAt(),
                request.getPaidAt(), request.getApprover(), request.getPaidBy(),
                request.getApprovalRemark());
    }

    private ExpenseDetailDto toDetail(ExpenseRequest request) {
        String projectName = projectRepository.findById(request.getProjectId())
                .map(Project::getProjectName).orElse(null);
        String subjectName = subjectRepository.findById(request.getSubjectCode())
                .map(Subject::getSubjectName).orElse(null);
        BalanceDto balance = balanceService.getBalance(request.getProjectId(), request.getSubjectCode());
        BigDecimal availableExcludingSelf = scale2(balance.available());
        if (DomainConstants.EXPENSE_OCCUPIED_STATUSES.contains(request.getStatus())) {
            availableExcludingSelf = scale2(availableExcludingSelf.add(scale2(request.getAmount())));
        }
        BigDecimal gap = gapOf(request.getAmount(), availableExcludingSelf);
        boolean hardBlock = appConfigService.hardBlockEnabled();
        boolean insufficient = Boolean.TRUE.equals(request.getInsufficientFlag());
        return new ExpenseDetailDto(request.getRequestId(), request.getProjectId(), projectName,
                request.getSubjectCode(), subjectName, scale2(request.getAmount()),
                request.getApplicant(), request.getDept(), request.getStatus(), insufficient,
                insufficient ? DomainConstants.EXPENSE_INSUFFICIENT_LABEL : null,
                request.getRemark(), request.getCreatedAt(), request.getApprovedAt(),
                request.getPaidAt(), request.getApprover(), request.getPaidBy(),
                request.getApprovalRemark(), balance, availableExcludingSelf, gap, hardBlock);
    }

    private Map<String, Object> auditDetail(ExpenseRequest request) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("requestId", request.getRequestId());
        detail.put("projectId", request.getProjectId());
        detail.put("subjectCode", request.getSubjectCode());
        detail.put("amount", scale2(request.getAmount()));
        detail.put("dept", request.getDept());
        detail.put("status", request.getStatus());
        if (request.getApplicant() != null) {
            detail.put("applicant", request.getApplicant());
        }
        return detail;
    }

    private Map<String, String> loadProjectNames(List<String> projectIds) {
        if (projectIds.isEmpty()) {
            return new HashMap<>();
        }
        return projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getProjectId, Project::getProjectName));
    }

    private Map<String, String> loadSubjectNames(List<String> subjectCodes) {
        if (subjectCodes.isEmpty()) {
            return new HashMap<>();
        }
        return subjectRepository.findAllById(subjectCodes).stream()
                .collect(Collectors.toMap(Subject::getSubjectCode, Subject::getSubjectName));
    }

    private String requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", message);
        }
        return value.trim();
    }

    private String currentOperator() {
        String username = CurrentUser.username();
        return username == null ? "anonymous" : username;
    }

    private LocalDate parseDate(String value, String message) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw BusinessException.badRequest("VALIDATION_ERROR", message);
        }
    }

    private BigDecimal gapOf(BigDecimal amount, BigDecimal available) {
        BigDecimal gap = scale2(scale2(amount).subtract(scale2(available)));
        return gap.signum() < 0 ? ZERO : gap;
    }

    private BigDecimal scale2(BigDecimal value) {
        return (value == null ? ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private String money(BigDecimal value) {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return "¥" + format.format(value);
    }

    private record Validated(String projectId, String projectName, String subjectCode,
                             String subjectName, BigDecimal amount, String dept, String remark) {
    }
}
