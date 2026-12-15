package com.rdbudget.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SettlementRepository settlementRepository;
    @Mock
    private BudgetVersionRepository versionRepository;
    @Mock
    private BudgetBaselineRepository baselineRepository;
    @Mock
    private BudgetAdjustmentRepository adjustmentRepository;
    @Mock
    private ExpenseRequestRepository expenseRequestRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private AuditService auditService;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private SettlementService service;

    @BeforeEach
    void setUpSecurityContext() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("pmo", "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_PMO"))));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private Project project(String projectId, String status, String currentNode) {
        Project project = new Project();
        project.setProjectId(projectId);
        project.setProjectName("项目" + projectId);
        project.setStatus(status);
        project.setCurrentNode(currentNode);
        project.setCreatedAt(LocalDateTime.now().minusDays(10));
        project.setUpdatedAt(LocalDateTime.now().minusDays(1));
        return project;
    }

    private Settlement settlement(Long id, String projectId, String budget, String adjustment,
                                  String actual, String balance, String detailJson) {
        Settlement settlement = new Settlement();
        settlement.setSettlementId(id);
        settlement.setProjectId(projectId);
        settlement.setBudgetTotal(new BigDecimal(budget));
        settlement.setAdjustmentTotal(new BigDecimal(adjustment));
        settlement.setActualTotal(new BigDecimal(actual));
        settlement.setBalance(new BigDecimal(balance));
        settlement.setDetailJson(detailJson);
        settlement.setCreatedBy("pmo");
        settlement.setCreatedAt(LocalDateTime.of(2026, 12, 15, 11, 0));
        return settlement;
    }

    private Subject subject(String code, String name) {
        Subject subject = new Subject();
        subject.setSubjectCode(code);
        subject.setSubjectName(name);
        return subject;
    }

    private Object[] row(String first, String amount) {
        return new Object[]{first, new BigDecimal(amount)};
    }

    private List<Object[]> rows(Object[]... items) {
        return new ArrayList<>(List.of(items));
    }

    private void stubSubjects() {
        when(subjectRepository.findAllByOrderBySubjectCodeAsc()).thenReturn(List.of(
                subject("CERT", "认证费"), subject("HR", "人工费"), subject("SAMPLE", "样机费")));
    }

    @Test
    void ensureNotLockedRejectsPendingAndSettledStatuses() {
        when(projectRepository.findById("R27001"))
                .thenReturn(Optional.of(project("R27001", "待结算", "EWP")));
        BusinessException pending = assertThrows(BusinessException.class,
                () -> service.ensureNotLocked("R27001"));
        assertEquals("SETTLEMENT_LOCKED", pending.getCode());
        assertEquals(HttpStatus.CONFLICT, pending.getStatus());
        assertEquals("项目已锁定结算，需先重开结算", pending.getMessage());

        when(projectRepository.findById("R27002"))
                .thenReturn(Optional.of(project("R27002", "已结算", "EWP")));
        BusinessException settled = assertThrows(BusinessException.class,
                () -> service.ensureNotLocked("R27002"));
        assertEquals("SETTLEMENT_LOCKED", settled.getCode());
        assertEquals("项目已锁定结算，需先重开结算", settled.getMessage());
    }

    @Test
    void ensureNotLockedAllowsUnlockedOrMissingProjects() {
        when(projectRepository.findById("R27001"))
                .thenReturn(Optional.of(project("R27001", "进行中", "EWP")));
        when(projectRepository.findById("R27002"))
                .thenReturn(Optional.of(project("R27002", "立项完成", "TR4")));
        when(projectRepository.findById("R99999")).thenReturn(Optional.empty());

        service.ensureNotLocked("R27001");
        service.ensureNotLocked("R27002");
        service.ensureNotLocked("R99999");
        service.ensureNotLocked("  ");
        service.ensureNotLocked(null);
    }

    @Test
    void markPendingSettlementMarksProjectAndAudits() {
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "进行中", "EWP")));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectDto dto = service.markPendingSettlement("R27001");

        assertEquals("R27001", dto.projectId());
        assertEquals("待结算", dto.status());
        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(projectCaptor.capture());
        assertEquals("待结算", projectCaptor.getValue().getStatus());
        assertNotNull(projectCaptor.getValue().getUpdatedAt());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).log(eq(DomainConstants.AUDIT_SETTLEMENT_PENDING), eq("PROJECT"),
                eq("R27001"), eq("pmo"), detailCaptor.capture());
        Map<String, Object> detail = detailCaptor.getValue();
        assertEquals("R27001", detail.get("projectId"));
        assertEquals("进行中", detail.get("fromStatus"));
        assertEquals("待结算", detail.get("toStatus"));
        assertEquals("EWP", detail.get("currentNode"));
    }

    @Test
    void markPendingSettlementAcceptsAllMarkableStatuses() {
        List<Project> projects = new ArrayList<>();
        for (String status : DomainConstants.SETTLEMENT_MARKABLE_STATUSES) {
            projects.add(project("R27001", status, "EWP"));
        }
        java.util.concurrent.atomic.AtomicInteger cursor = new java.util.concurrent.atomic.AtomicInteger();
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenAnswer(inv -> Optional.of(projects.get(cursor.getAndIncrement())));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        for (int i = 0; i < projects.size(); i++) {
            ProjectDto dto = service.markPendingSettlement("R27001");
            assertEquals("待结算", dto.status());
            assertEquals("待结算", projects.get(i).getStatus());
        }
        verify(auditService, org.mockito.Mockito.times(3)).log(
                eq(DomainConstants.AUDIT_SETTLEMENT_PENDING), eq("PROJECT"),
                eq("R27001"), eq("pmo"), any());
    }

    @Test
    void markPendingSettlementRejectsNonEwpProject() {
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "进行中", "TR5")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.markPendingSettlement("R27001"));

        assertEquals("EWP_REQUIRED", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅当前节点为 EWP 的项目可标记待结算", ex.getMessage());
        verify(projectRepository, never()).save(any());
        verify(auditService, never()).log(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void markPendingSettlementRejectsNonMarkableStatus() {
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "待结算", "EWP")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.markPendingSettlement("R27001"));

        assertEquals("INVALID_STATUS_TRANSITION", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅进行中的项目可标记待结算", ex.getMessage());
    }

    @Test
    void markPendingSettlementRejectsMissingProject() {
        when(projectRepository.findByProjectIdForUpdate("R99999")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.markPendingSettlement("R99999"));

        assertEquals("PROJECT_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void createSettlementSnapshotsTotalsDetailsUpdatesStatusAndAudits() {
        Project project = project("R27001", "待结算", "EWP");
        when(projectRepository.findByProjectIdForUpdate("R27001")).thenReturn(Optional.of(project));
        BudgetVersion effective = new BudgetVersion();
        effective.setId(3L);
        effective.setProjectId("R27001");
        effective.setVersion(2);
        effective.setStatus(DomainConstants.BUDGET_FROZEN);
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc("R27001",
                List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN)))
                .thenReturn(Optional.of(effective));
        when(baselineRepository.sumBySubjectAndBearParty("R27001", 2, DomainConstants.BEAR_PARTY_COMPANY))
                .thenReturn(rows(new Object[]{"SAMPLE", new BigDecimal("100000.00")},
                        new Object[]{"HR", new BigDecimal("50000.00")}));
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(rows(new Object[]{"SAMPLE", new BigDecimal("20000.00")},
                        new Object[]{"CERT", new BigDecimal("-5000.00")}));
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001",
                DomainConstants.EXPENSE_OCCUPIED_STATUSES))
                .thenReturn(rows(new Object[]{"SAMPLE", new BigDecimal("30000.00")}));
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001",
                List.of(DomainConstants.EXPENSE_PAID)))
                .thenReturn(rows(new Object[]{"SAMPLE", new BigDecimal("140000.00")},
                        new Object[]{"HR", new BigDecimal("30000.00")}));
        stubSubjects();
        when(settlementRepository.save(any(Settlement.class))).thenAnswer(inv -> {
            Settlement saved = inv.getArgument(0);
            saved.setSettlementId(1L);
            return saved;
        });
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        SettlementDetailDto dto = service.createSettlement("R27001");

        assertEquals(1L, dto.settlementId());
        assertEquals("R27001", dto.projectId());
        assertEquals("项目R27001", dto.projectName());
        assertEquals(0, dto.budgetTotal().compareTo(new BigDecimal("150000.00")));
        assertEquals(0, dto.adjustmentTotal().compareTo(new BigDecimal("15000.00")));
        assertEquals(0, dto.adjustedBudgetTotal().compareTo(new BigDecimal("165000.00")));
        assertEquals(0, dto.actualTotal().compareTo(new BigDecimal("170000.00")));
        assertEquals(0, dto.balance().compareTo(new BigDecimal("-5000.00")));
        assertEquals("pmo", dto.createdBy());
        assertEquals("已结算", dto.projectStatus());
        assertTrue(dto.effective());
        assertEquals(3, dto.details().size());

        SettlementDetailItem cert = dto.details().get(0);
        assertEquals("CERT", cert.subjectCode());
        assertEquals("认证费", cert.subjectName());
        assertEquals(0, cert.budgetAmount().compareTo(new BigDecimal("0.00")));
        assertEquals(0, cert.adjustmentTotal().compareTo(new BigDecimal("-5000.00")));
        assertEquals(0, cert.adjustedBudget().compareTo(new BigDecimal("-5000.00")));
        assertEquals(0, cert.occupied().compareTo(new BigDecimal("0.00")));
        assertEquals(0, cert.actualTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, cert.balance().compareTo(new BigDecimal("-5000.00")));

        SettlementDetailItem hr = dto.details().get(1);
        assertEquals("HR", hr.subjectCode());
        assertEquals(0, hr.budgetAmount().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, hr.adjustedBudget().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, hr.actualTotal().compareTo(new BigDecimal("30000.00")));
        assertEquals(0, hr.balance().compareTo(new BigDecimal("20000.00")));

        SettlementDetailItem sample = dto.details().get(2);
        assertEquals("SAMPLE", sample.subjectCode());
        assertEquals(0, sample.budgetAmount().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, sample.adjustmentTotal().compareTo(new BigDecimal("20000.00")));
        assertEquals(0, sample.adjustedBudget().compareTo(new BigDecimal("120000.00")));
        assertEquals(0, sample.occupied().compareTo(new BigDecimal("30000.00")));
        assertEquals(0, sample.actualTotal().compareTo(new BigDecimal("140000.00")));
        assertEquals(0, sample.balance().compareTo(new BigDecimal("-20000.00")));

        ArgumentCaptor<Settlement> settlementCaptor = ArgumentCaptor.forClass(Settlement.class);
        verify(settlementRepository).save(settlementCaptor.capture());
        Settlement saved = settlementCaptor.getValue();
        assertEquals("R27001", saved.getProjectId());
        assertEquals(0, saved.getBudgetTotal().compareTo(new BigDecimal("150000.00")));
        assertEquals(0, saved.getAdjustmentTotal().compareTo(new BigDecimal("15000.00")));
        assertEquals(0, saved.getActualTotal().compareTo(new BigDecimal("170000.00")));
        assertEquals(0, saved.getBalance().compareTo(new BigDecimal("-5000.00")));
        assertEquals("pmo", saved.getCreatedBy());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getDetailJson());
        assertTrue(saved.getDetailJson().contains("\"subjectCode\":\"CERT\""));

        assertEquals("已结算", project.getStatus());
        verify(projectRepository).save(project);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).log(eq(DomainConstants.AUDIT_SETTLEMENT_CREATE), eq("SETTLEMENT"),
                eq("1"), eq("pmo"), detailCaptor.capture());
        Map<String, Object> audit = detailCaptor.getValue();
        assertEquals(1L, audit.get("settlementId"));
        assertEquals("R27001", audit.get("projectId"));
        assertEquals("待结算", audit.get("fromStatus"));
        assertEquals("已结算", audit.get("toStatus"));
        assertEquals(new BigDecimal("150000.00"), audit.get("budgetTotal"));
        assertEquals(new BigDecimal("15000.00"), audit.get("adjustmentTotal"));
        assertEquals(new BigDecimal("170000.00"), audit.get("actualTotal"));
        assertEquals(new BigDecimal("-5000.00"), audit.get("balance"));
    }

    @Test
    void createSettlementUsesZeroBudgetWhenNoEffectiveVersionExists() {
        Project project = project("R27001", "待结算", "EWP");
        when(projectRepository.findByProjectIdForUpdate("R27001")).thenReturn(Optional.of(project));
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc("R27001",
                List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN)))
                .thenReturn(Optional.empty());
        when(adjustmentRepository.sumDeltaBySubject("R27001", DomainConstants.ADJUST_APPROVED))
                .thenReturn(List.of());
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001",
                DomainConstants.EXPENSE_OCCUPIED_STATUSES)).thenReturn(List.of());
        when(expenseRequestRepository.sumBySubjectAndStatuses("R27001",
                List.of(DomainConstants.EXPENSE_PAID))).thenReturn(List.of());
        when(subjectRepository.findAllByOrderBySubjectCodeAsc())
                .thenReturn(List.of(subject("CERT", "认证费"), subject("SAMPLE", "样机费")));
        when(settlementRepository.save(any(Settlement.class))).thenAnswer(inv -> {
            Settlement saved = inv.getArgument(0);
            saved.setSettlementId(2L);
            return saved;
        });
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        SettlementDetailDto dto = service.createSettlement("R27001");

        assertEquals(0, dto.budgetTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, dto.adjustmentTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, dto.actualTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, dto.balance().compareTo(new BigDecimal("0.00")));
        assertEquals(2, dto.details().size());
        dto.details().forEach(item -> {
            assertEquals(0, item.budgetAmount().compareTo(new BigDecimal("0.00")));
            assertEquals(0, item.balance().compareTo(new BigDecimal("0.00")));
        });
        verify(baselineRepository, never()).sumBySubjectAndBearParty(anyString(), any(), anyString());
    }

    @Test
    void createSettlementRejectsNonPendingProject() {
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "已结算", "EWP")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSettlement("R27001"));

        assertEquals("INVALID_STATUS_TRANSITION", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅待结算项目可生成结算单", ex.getMessage());
        verify(settlementRepository, never()).save(any());
    }

    @Test
    void createSettlementRejectsNonEwpProject() {
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "待结算", "TR5")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSettlement("R27001"));

        assertEquals("EWP_REQUIRED", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅当前节点为 EWP 的项目可生成结算单", ex.getMessage());
    }

    @Test
    void createSettlementRejectsMissingProject() {
        when(projectRepository.findByProjectIdForUpdate("R99999")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSettlement("R99999"));

        assertEquals("PROJECT_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void reopenSettlementRestoresInProgressAndAuditsWithoutChangingSettlement() throws Exception {
        List<SettlementDetailItem> items = List.of(new SettlementDetailItem("SAMPLE", "样机费",
                new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                new BigDecimal("120000.00"), new BigDecimal("30000.00"),
                new BigDecimal("140000.00"), new BigDecimal("-20000.00")));
        String detailJson = objectMapper.writeValueAsString(items);
        Settlement settlement = settlement(5L, "R27001", "100000.00", "20000.00",
                "140000.00", "-20000.00", detailJson);
        Project project = project("R27001", "已结算", "EWP");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findByProjectIdForUpdate("R27001")).thenReturn(Optional.of(project));
        when(settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc("R27001"))
                .thenReturn(Optional.of(settlement));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        SettlementDetailDto dto = service.reopenSettlement(5L, new ReopenSettlementRequest(" 需要补充材料 "));

        assertEquals(5L, dto.settlementId());
        assertEquals("项目R27001", dto.projectName());
        assertEquals("进行中", dto.projectStatus());
        assertFalse(dto.effective());
        assertEquals(1, dto.details().size());
        assertEquals(0, dto.details().get(0).balance().compareTo(new BigDecimal("-20000.00")));
        assertEquals(0, dto.adjustmentTotal().compareTo(new BigDecimal("20000.00")));
        assertEquals(0, dto.adjustedBudgetTotal().compareTo(new BigDecimal("120000.00")));
        assertEquals(0, dto.actualTotal().compareTo(new BigDecimal("140000.00")));
        assertEquals(0, dto.balance().compareTo(new BigDecimal("-20000.00")));

        assertEquals("进行中", project.getStatus());
        verify(projectRepository).save(project);
        verify(settlementRepository, never()).save(any());
        assertEquals(0, settlement.getBalance().compareTo(new BigDecimal("-20000.00")));
        assertEquals(detailJson, settlement.getDetailJson());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).log(eq(DomainConstants.AUDIT_SETTLEMENT_REOPEN), eq("SETTLEMENT"),
                eq("5"), eq("pmo"), detailCaptor.capture());
        Map<String, Object> audit = detailCaptor.getValue();
        assertEquals(5L, audit.get("settlementId"));
        assertEquals("R27001", audit.get("projectId"));
        assertEquals("已结算", audit.get("fromStatus"));
        assertEquals("进行中", audit.get("toStatus"));
        assertEquals("需要补充材料", audit.get("remark"));
        assertEquals(new BigDecimal("100000.00"), audit.get("budgetTotal"));
        assertEquals(new BigDecimal("20000.00"), audit.get("adjustmentTotal"));
        assertEquals(new BigDecimal("140000.00"), audit.get("actualTotal"));
        assertEquals(new BigDecimal("-20000.00"), audit.get("balance"));
    }

    @Test
    void reopenSettlementWithBlankOrMissingRemarkStoresNull() {
        Settlement settlement = settlement(5L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        Project project = project("R27001", "已结算", "EWP");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findByProjectIdForUpdate("R27001")).thenReturn(Optional.of(project));
        when(settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc("R27001"))
                .thenReturn(Optional.of(settlement));
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        service.reopenSettlement(5L, new ReopenSettlementRequest("   "));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).log(eq(DomainConstants.AUDIT_SETTLEMENT_REOPEN), eq("SETTLEMENT"),
                eq("5"), eq("pmo"), detailCaptor.capture());
        assertNull(detailCaptor.getValue().get("remark"));
    }

    @Test
    void reopenSettlementRejectsRemarkLongerThan500Chars() {
        String longRemark = "a".repeat(501);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reopenSettlement(5L, new ReopenSettlementRequest(longRemark)));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("重开说明不超过 500 字", ex.getMessage());
    }

    @Test
    void reopenSettlementRejectsMissingSettlement() {
        when(settlementRepository.findById(99L)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reopenSettlement(99L, null));

        assertEquals("SETTLEMENT_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("结算单不存在", ex.getMessage());
    }

    @Test
    void reopenSettlementRejectsNonSettledProject() {
        Settlement settlement = settlement(5L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "进行中", "EWP")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reopenSettlement(5L, null));

        assertEquals("INVALID_STATUS_TRANSITION", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅已结算项目可重开结算", ex.getMessage());
        verify(auditService, never()).log(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void reopenSettlementRejectsNonLatestSettlement() {
        Settlement settlement = settlement(5L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        Settlement latest = settlement(6L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findByProjectIdForUpdate("R27001"))
                .thenReturn(Optional.of(project("R27001", "已结算", "EWP")));
        when(settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc("R27001"))
                .thenReturn(Optional.of(latest));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reopenSettlement(5L, null));

        assertEquals("SETTLEMENT_NOT_ACTIVE", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("仅当前生效结算单可重开", ex.getMessage());
        verify(projectRepository, never()).save(any());
    }

    @Test
    void reopenSettlementRejectsMissingProject() {
        Settlement settlement = settlement(5L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findByProjectIdForUpdate("R27001")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reopenSettlement(5L, null));

        assertEquals("PROJECT_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void getSettlementReturnsEffectiveDetailAndParsesJson() throws Exception {
        List<SettlementDetailItem> items = List.of(new SettlementDetailItem("SAMPLE", "样机费",
                new BigDecimal("100000.00"), new BigDecimal("0.00"),
                new BigDecimal("100000.00"), new BigDecimal("0.00"),
                new BigDecimal("60000.00"), new BigDecimal("40000.00")));
        Settlement settlement = settlement(5L, "R27001", "100000.00", "0.00",
                "60000.00", "40000.00", objectMapper.writeValueAsString(items));
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(settlement));
        when(projectRepository.findById("R27001"))
                .thenReturn(Optional.of(project("R27001", "已结算", "EWP")));
        when(settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc("R27001"))
                .thenReturn(Optional.of(settlement));

        SettlementDetailDto dto = service.getSettlement(5L);

        assertEquals(5L, dto.settlementId());
        assertEquals("R27001", dto.projectId());
        assertEquals("项目R27001", dto.projectName());
        assertEquals("已结算", dto.projectStatus());
        assertTrue(dto.effective());
        assertEquals(1, dto.details().size());
        assertEquals(0, dto.details().get(0).actualTotal().compareTo(new BigDecimal("60000.00")));
        assertEquals(0, dto.details().get(0).balance().compareTo(new BigDecimal("40000.00")));
    }

    @Test
    void getSettlementMarksEffectiveFalseWhenProjectNotSettledOrNotLatest() {
        Settlement old = settlement(5L, "R27001", "100000.00", "0.00",
                "60000.00", "40000.00", "[]");
        Settlement latest = settlement(6L, "R27001", "100000.00", "0.00",
                "60000.00", "40000.00", "[]");
        when(settlementRepository.findById(5L)).thenReturn(Optional.of(old));
        when(projectRepository.findById("R27001"))
                .thenReturn(Optional.of(project("R27001", "已结算", "EWP")));
        when(settlementRepository.findFirstByProjectIdOrderBySettlementIdDesc("R27001"))
                .thenReturn(Optional.of(latest));

        assertFalse(service.getSettlement(5L).effective());

        when(projectRepository.findById("R27001"))
                .thenReturn(Optional.of(project("R27001", "进行中", "EWP")));
        SettlementDetailDto reopened = service.getSettlement(5L);
        assertFalse(reopened.effective());
        assertEquals("进行中", reopened.projectStatus());
    }

    @Test
    void getSettlementRejectsMissingSettlement() {
        when(settlementRepository.findById(404L)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getSettlement(404L));

        assertEquals("SETTLEMENT_NOT_FOUND", ex.getCode());
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("结算单不存在", ex.getMessage());
    }

    @Test
    void listSettlementsClampsPagingAndComputesEffectiveFlags() {
        Settlement first = settlement(1L, "R27001", "100000.00", "10000.00",
                "60000.00", "50000.00", "[]");
        Settlement second = settlement(2L, "R27001", "100000.00", "10000.00",
                "70000.00", "40000.00", "[]");
        when(settlementRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(second, first), PageRequest.of(0, 100), 2));
        when(projectRepository.findAllById(any()))
                .thenReturn(List.of(project("R27001", "已结算", "EWP")));
        when(settlementRepository.findByProjectIdInOrderBySettlementIdDesc(anyCollection()))
                .thenReturn(List.of(second, first));

        PageResult<SettlementSummaryDto> page = service.listSettlements(null, 0, 1000);

        assertEquals(1, page.page());
        assertEquals(100, page.size());
        assertEquals(2, page.total());
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(settlementRepository).findAll(pageableCaptor.capture());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
        assertEquals(2, pageableCaptor.getValue().getSort().getOrderFor("createdAt").getDirection()
                .isDescending() ? 2 : 0);
        assertTrue(pageableCaptor.getValue().getSort().getOrderFor("createdAt").isDescending());
        assertTrue(pageableCaptor.getValue().getSort().getOrderFor("settlementId").isDescending());

        SettlementSummaryDto latestDto = page.items().get(0);
        assertEquals(2L, latestDto.settlementId());
        assertEquals("R27001", latestDto.projectId());
        assertEquals("项目R27001", latestDto.projectName());
        assertEquals(0, latestDto.budgetTotal().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, latestDto.adjustmentTotal().compareTo(new BigDecimal("10000.00")));
        assertEquals(0, latestDto.adjustedBudgetTotal().compareTo(new BigDecimal("110000.00")));
        assertEquals(0, latestDto.actualTotal().compareTo(new BigDecimal("70000.00")));
        assertEquals(0, latestDto.balance().compareTo(new BigDecimal("40000.00")));
        assertEquals("pmo", latestDto.createdBy());
        assertEquals("已结算", latestDto.projectStatus());
        assertTrue(latestDto.effective());

        SettlementSummaryDto olderDto = page.items().get(1);
        assertEquals(1L, olderDto.settlementId());
        assertFalse(olderDto.effective());
    }

    @Test
    void listSettlementsFiltersByTrimmedProjectId() {
        Settlement first = settlement(1L, "R27001", "100000.00", "0.00",
                "0.00", "100000.00", "[]");
        when(settlementRepository.findByProjectId(eq("R27001"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first), PageRequest.of(0, 10), 1));
        when(projectRepository.findAllById(any()))
                .thenReturn(List.of(project("R27001", "进行中", "EWP")));
        when(settlementRepository.findByProjectIdInOrderBySettlementIdDesc(anyCollection()))
                .thenReturn(List.of(first));

        PageResult<SettlementSummaryDto> page = service.listSettlements(" R27001 ", -3, 0);

        assertEquals(1, page.page());
        assertEquals(1, page.size());
        assertFalse(page.items().get(0).effective());
        verify(settlementRepository).findByProjectId(eq("R27001"), any(Pageable.class));
    }

    @Test
    void listSettlementsReturnsEmptyPage() {
        when(settlementRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));
        when(projectRepository.findAllById(any())).thenReturn(List.of());

        PageResult<SettlementSummaryDto> page = service.listSettlements(null, 1, 10);

        assertTrue(page.items().isEmpty());
        assertEquals(0, page.total());
    }

    @Test
    void listEwpProjectsIncludesLatestSettlementSummary() {
        Project pending = project("R27001", "待结算", "EWP");
        Project settled = project("R27002", "已结算", "EWP");
        when(projectRepository.findByCurrentNodeOrStatusInOrderByProjectIdAsc("EWP",
                List.of(DomainConstants.PROJECT_STATUS_PENDING_SETTLEMENT,
                        DomainConstants.PROJECT_STATUS_SETTLED)))
                .thenReturn(List.of(pending, settled));
        Settlement latest = settlement(9L, "R27002", "200000.00", "20000.00",
                "180000.00", "40000.00", "[]");
        when(settlementRepository.findByProjectIdInOrderBySettlementIdDesc(
                List.of("R27001", "R27002"))).thenReturn(List.of(latest));

        EwpProjectsDto result = service.listEwpProjects();

        assertEquals(2, result.items().size());
        EwpProjectDto first = result.items().get(0);
        assertEquals("R27001", first.projectId());
        assertEquals("项目R27001", first.projectName());
        assertEquals("EWP", first.currentNode());
        assertEquals("待结算", first.status());
        assertNull(first.latestSettlementId());
        assertNull(first.latestSettlementAt());
        assertNull(first.latestBalance());

        EwpProjectDto second = result.items().get(1);
        assertEquals("R27002", second.projectId());
        assertEquals("已结算", second.status());
        assertEquals(9L, second.latestSettlementId());
        assertEquals(latest.getCreatedAt(), second.latestSettlementAt());
        assertEquals(new BigDecimal("40000.00"), second.latestBalance());
        assertNotEquals(first, second);
    }
}
