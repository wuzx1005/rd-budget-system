package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseRequestServiceTest {

    @Mock
    private ExpenseRequestRepository expenseRequestRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private BalanceLockRepository balanceLockRepository;
    @Mock
    private BalanceService balanceService;
    @Mock
    private AppConfigService appConfigService;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private ExpenseRequestService service;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsDraftWithInsufficientFlagFalseAndAudit() {
        authenticate("applicant", "ROLE_APPLICANT");
        stubProjectAndSubject();
        when(expenseRequestRepository.save(any(ExpenseRequest.class)))
                .thenAnswer(inv -> {
                    ExpenseRequest request = inv.getArgument(0);
                    request.setRequestId(10L);
                    return request;
                });

        ExpenseRequestDto dto = service.create(new ExpenseRequestPayload(
                "R27001", "HR", new BigDecimal("1000.50"), "研发部", "测试申请"));

        assertEquals(10L, dto.requestId());
        assertEquals("R27001 智能终端研发项目", dto.projectName());
        assertEquals("人力", dto.subjectName());
        assertEquals(DomainConstants.EXPENSE_DRAFT, dto.status());
        assertFalse(dto.insufficientFlag());
        assertEquals("applicant", dto.applicant());
        verify(auditService).log(eq("EXPENSE_CREATE"), eq("EXPENSE_REQUEST"), eq("10"),
                eq("applicant"), anyMap());
    }

    @Test
    void rejectsInvalidAmount() {
        stubProjectAndSubject();

        BusinessException zero = assertThrows(BusinessException.class,
                () -> service.create(new ExpenseRequestPayload(
                        "R27001", "HR", new BigDecimal("0"), "研发部", null)));
        assertEquals("EXPENSE_AMOUNT_INVALID", zero.getCode());

        BusinessException scale = assertThrows(BusinessException.class,
                () -> service.create(new ExpenseRequestPayload(
                        "R27001", "HR", new BigDecimal("1.234"), "研发部", null)));
        assertEquals("EXPENSE_AMOUNT_INVALID", scale.getCode());
        verify(expenseRequestRepository, never()).save(any());
    }

    @Test
    void submitSoftMarksInsufficientAndAuditsGap() {
        authenticate("applicant", "ROLE_APPLICANT");
        ExpenseRequest request = request(1L, DomainConstants.EXPENSE_DRAFT, "1000.00", "applicant");
        when(expenseRequestRepository.findById(1L)).thenReturn(Optional.of(request));
        when(expenseRequestRepository.save(any(ExpenseRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("400.00"));
        when(appConfigService.hardBlockEnabled()).thenReturn(false);

        ExpenseDetailDto detail = service.submit(1L);

        assertEquals(DomainConstants.EXPENSE_PENDING, detail.status());
        assertTrue(detail.insufficientFlag());
        assertEquals(DomainConstants.EXPENSE_INSUFFICIENT_LABEL, detail.insufficientLabel());
        verify(balanceLockRepository).ensureLockRow("R27001", "HR");
        verify(balanceLockRepository).lockForUpdate("R27001", "HR");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).log(eq("EXPENSE_SUBMIT"), eq("EXPENSE_REQUEST"), eq("1"),
                eq("applicant"), captor.capture());
        assertEquals(new BigDecimal("600.00"), captor.getValue().get("gap"));
        assertEquals(true, captor.getValue().get("insufficientFlag"));
    }

    @Test
    void submitHardBlockRejectsAndKeepsDraft() {
        authenticate("applicant", "ROLE_APPLICANT");
        ExpenseRequest request = request(1L, DomainConstants.EXPENSE_DRAFT, "1000.00", "applicant");
        when(expenseRequestRepository.findById(1L)).thenReturn(Optional.of(request));
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("400.00"));
        when(appConfigService.hardBlockEnabled()).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(1L));

        assertEquals("BALANCE_INSUFFICIENT", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        assertTrue(ex.getMessage().contains("¥600.00"));
        assertEquals(DomainConstants.EXPENSE_DRAFT, request.getStatus());
        verify(expenseRequestRepository, never()).save(any());
        verify(auditService, never()).log(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void approveMovesPendingToOccupied() {
        authenticate("finlead", "ROLE_FIN_LEAD");
        ExpenseRequest request = request(2L, DomainConstants.EXPENSE_PENDING, "1000.00", "applicant");
        when(expenseRequestRepository.findById(2L)).thenReturn(Optional.of(request));
        when(expenseRequestRepository.save(any(ExpenseRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("1500.00"));

        ExpenseDetailDto detail = service.approve(2L, new ExpenseRemarkRequest("同意"));

        assertEquals(DomainConstants.EXPENSE_OCCUPIED, detail.status());
        assertEquals("finlead", detail.approver());
        assertNotNull(detail.approvedAt());
        assertEquals("同意", detail.approvalRemark());
        verify(auditService).log(eq("EXPENSE_APPROVE"), eq("EXPENSE_REQUEST"), eq("2"),
                eq("finlead"), anyMap());
    }

    @Test
    void rejectRequiresRemarkThenReleasesOccupancy() {
        authenticate("finlead", "ROLE_FIN_LEAD");
        ExpenseRequest request = request(3L, DomainConstants.EXPENSE_PENDING, "1000.00", "applicant");
        when(expenseRequestRepository.findById(3L)).thenReturn(Optional.of(request));
        when(expenseRequestRepository.save(any(ExpenseRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("2000.00"));

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.reject(3L, new ExpenseRemarkRequest("  ")));
        assertEquals("EXPENSE_REMARK_REQUIRED", missing.getCode());
        verify(expenseRequestRepository, never()).save(any());

        ExpenseDetailDto detail = service.reject(3L, new ExpenseRemarkRequest("预算不足驳回"));

        assertEquals(DomainConstants.EXPENSE_REJECTED, detail.status());
        assertEquals("预算不足驳回", detail.approvalRemark());
        verify(auditService).log(eq("EXPENSE_REJECT"), eq("EXPENSE_REQUEST"), eq("3"),
                eq("finlead"), anyMap());
    }

    @Test
    void payTransitionsOccupiedToPaid() {
        authenticate("finlead", "ROLE_FIN_LEAD");
        ExpenseRequest request = request(4L, DomainConstants.EXPENSE_OCCUPIED, "1000.00", "applicant");
        when(expenseRequestRepository.findById(4L)).thenReturn(Optional.of(request));
        when(expenseRequestRepository.save(any(ExpenseRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("2000.00"));

        ExpenseDetailDto detail = service.pay(4L, new ExpenseRemarkRequest("已付款"));

        assertEquals(DomainConstants.EXPENSE_PAID, detail.status());
        assertEquals("finlead", detail.paidBy());
        assertNotNull(detail.paidAt());
        verify(auditService).log(eq("EXPENSE_PAY"), eq("EXPENSE_REQUEST"), eq("4"),
                eq("finlead"), anyMap());
    }

    @Test
    void voidAllowsOccupiedAndRejectsPaid() {
        authenticate("applicant", "ROLE_APPLICANT");
        ExpenseRequest occupied = request(5L, DomainConstants.EXPENSE_OCCUPIED, "1000.00", "applicant");
        when(expenseRequestRepository.findById(5L)).thenReturn(Optional.of(occupied));
        when(expenseRequestRepository.save(any(ExpenseRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("2000.00"));

        ExpenseDetailDto detail = service.voidRequest(5L, new ExpenseRemarkRequest("取消申请"));
        assertEquals(DomainConstants.EXPENSE_VOIDED, detail.status());
        assertEquals("取消申请", detail.approvalRemark());
        verify(auditService).log(eq("EXPENSE_VOID"), eq("EXPENSE_REQUEST"), eq("5"),
                eq("applicant"), anyMap());

        ExpenseRequest paid = request(6L, DomainConstants.EXPENSE_PAID, "1000.00", "applicant");
        when(expenseRequestRepository.findById(6L)).thenReturn(Optional.of(paid));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.voidRequest(6L, null));
        assertEquals("INVALID_STATUS_TRANSITION", ex.getCode());
    }

    @Test
    void applicantCannotOperateOthersRequest() {
        authenticate("applicant", "ROLE_APPLICANT");
        ExpenseRequest request = request(7L, DomainConstants.EXPENSE_DRAFT, "1000.00", "other");
        when(expenseRequestRepository.findById(7L)).thenReturn(Optional.of(request));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.submit(7L));

        assertEquals("FORBIDDEN", ex.getCode());
        assertEquals(403, ex.getStatus().value());
        verifyNoInteractions(balanceLockRepository);
        verify(expenseRequestRepository, never()).save(any());
    }

    @Test
    void detailComputesAvailableExcludingSelfAndGap() {
        ExpenseRequest request = request(8L, DomainConstants.EXPENSE_PENDING, "1000.00", "applicant");
        when(expenseRequestRepository.findById(8L)).thenReturn(Optional.of(request));
        stubProjectAndSubject();
        when(balanceService.getBalance("R27001", "HR")).thenReturn(balance("-200.00"));
        when(appConfigService.hardBlockEnabled()).thenReturn(true);

        ExpenseDetailDto detail = service.detail(8L);

        assertEquals(new BigDecimal("800.00"), detail.availableExcludingSelf());
        assertEquals(new BigDecimal("200.00"), detail.gap());
        assertTrue(detail.hardBlockEnabled());
        assertEquals(new BigDecimal("-200.00"), detail.balance().available());
    }

    private void authenticate(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null,
                        List.of(new SimpleGrantedAuthority(role))));
    }

    private void stubProjectAndSubject() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setProjectName("R27001 智能终端研发项目");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        Subject subject = new Subject();
        subject.setSubjectCode("HR");
        subject.setSubjectName("人力");
        subject.setEnabled(true);
        when(subjectRepository.findById("HR")).thenReturn(Optional.of(subject));
    }

    private ExpenseRequest request(Long id, String status, String amount, String applicant) {
        ExpenseRequest request = new ExpenseRequest();
        request.setRequestId(id);
        request.setProjectId("R27001");
        request.setSubjectCode("HR");
        request.setAmount(new BigDecimal(amount));
        request.setApplicant(applicant);
        request.setDept("研发部");
        request.setStatus(status);
        request.setInsufficientFlag(false);
        request.setCreatedAt(LocalDateTime.of(2026, 12, 15, 9, 0));
        return request;
    }

    private BalanceDto balance(String available) {
        BigDecimal adjusted = new BigDecimal("5000.00");
        BigDecimal availableValue = new BigDecimal(available);
        BigDecimal occupied = new BigDecimal("1000.00");
        BigDecimal incurred = new BigDecimal("500.00");
        BigDecimal overSpent = availableValue.signum() < 0
                ? availableValue.negate().setScale(2) : new BigDecimal("0.00");
        return new BalanceDto("R27001", "HR", "人力", 1, "V1.0",
                adjusted, adjusted, new BigDecimal("0.00"), adjusted, new BigDecimal("0.00"),
                occupied, incurred, occupied.add(incurred), availableValue, overSpent,
                availableValue.signum() < 0);
    }
}
