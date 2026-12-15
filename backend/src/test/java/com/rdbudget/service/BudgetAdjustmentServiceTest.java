package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentGroupDto;
import com.rdbudget.dto.AdjustmentDtos.CreateAdjustmentRequest;
import com.rdbudget.dto.AdjustmentDtos.RejectAdjustmentRequest;
import com.rdbudget.entity.BudgetAdjustment;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetAdjustmentServiceTest {

    @Mock
    private BudgetAdjustmentRepository adjustmentRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private ReconciliationService reconciliationService;
    @Mock
    private AppConfigService appConfigService;
    @Mock
    private AuditService auditService;
    @Mock
    private SettlementService settlementService;

    @InjectMocks
    private BudgetAdjustmentService service;

    @Test
    void createsTransferPairWithConservedDeltas() {
        stubProject();
        stubSubject("CERT");
        stubSubject("SAMPLE");
        when(reconciliationService.adjustedBudget("R27001", "CERT"))
                .thenReturn(new BigDecimal("50000.00"));
        when(reconciliationService.adjustedBudget("R27001", "SAMPLE"))
                .thenReturn(new BigDecimal("0.00"));
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));
        stubSaves();

        AdjustmentGroupDto group = service.create(new CreateAdjustmentRequest("R27001",
                DomainConstants.ADJUST_REQUEST_TRANSFER, null, "CERT", "SAMPLE",
                new BigDecimal("10000.00"), null, "样机费用增加", null));

        assertEquals(2, group.records().size());
        assertNotNull(group.pairGroup());
        assertEquals("科目调剂", group.requestType());
        assertEquals(0, group.totalDelta().compareTo(BigDecimal.ZERO));
        BudgetAdjustment out = saved(0);
        BudgetAdjustment in = saved(1);
        assertEquals(DomainConstants.ADJUST_TRANSFER_OUT, out.getAdjustType());
        assertEquals(0, out.getDelta().compareTo(new BigDecimal("-10000.00")));
        assertEquals(0, out.getAfterAmount().compareTo(new BigDecimal("40000.00")));
        assertEquals(DomainConstants.ADJUST_TRANSFER_IN, in.getAdjustType());
        assertEquals(0, in.getDelta().compareTo(new BigDecimal("10000.00")));
        assertEquals(0, in.getAfterAmount().compareTo(new BigDecimal("10000.00")));
        verify(auditService).log(eq("ADJUST_CREATE"), eq("BUDGET_ADJUSTMENT"), anyString(),
                isNull(), anyMap());
    }

    @Test
    void rejectsTransferAboveCap() {
        stubProject();
        stubSubject("CERT");
        stubSubject("SAMPLE");
        when(reconciliationService.adjustedBudget("R27001", "CERT"))
                .thenReturn(new BigDecimal("50000.00"));
        when(reconciliationService.adjustedBudget("R27001", "SAMPLE"))
                .thenReturn(new BigDecimal("0.00"));
        when(appConfigService.transferCapRatio()).thenReturn(new BigDecimal("0.20"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(new CreateAdjustmentRequest("R27001",
                        DomainConstants.ADJUST_REQUEST_TRANSFER, null, "CERT", "SAMPLE",
                        new BigDecimal("11000.00"), null, "超出上限", null)));

        assertEquals("TRANSFER_CAP_EXCEEDED", ex.getCode());
        assertEquals("转出金额超出调剂上限 ¥10,000.00", ex.getMessage());
    }

    @Test
    void budgetChangeRequiresEvidence() {
        stubProject();
        stubSubject("SAMPLE");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(new CreateAdjustmentRequest("R27001",
                        DomainConstants.ADJUST_CHANGE, "SAMPLE", null, null, null,
                        new BigDecimal("3000.00"), "客户追加需求", null)));

        assertEquals("ADJUST_EVIDENCE_REQUIRED", ex.getCode());
    }

    @Test
    void submitFreezesLatestAdjustedBudget() {
        BudgetAdjustment record = new BudgetAdjustment();
        record.setAdjustId(5L);
        record.setProjectId("R27001");
        record.setSubjectCode("SAMPLE");
        record.setAdjustType(DomainConstants.ADJUST_BASELINE);
        record.setBeforeAmount(new BigDecimal("0.00"));
        record.setAfterAmount(new BigDecimal("3000.00"));
        record.setDelta(new BigDecimal("3000.00"));
        record.setReason("补录");
        record.setStatus(DomainConstants.ADJUST_DRAFT);
        record.setOperator("finance");
        record.setOperatedAt(LocalDateTime.now());
        when(adjustmentRepository.findById(5L)).thenReturn(Optional.of(record));
        when(reconciliationService.adjustedBudget("R27001", "SAMPLE"))
                .thenReturn(new BigDecimal("20000.00"));
        when(adjustmentRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        stubProject();

        AdjustmentGroupDto group = service.submit(5L);

        assertEquals(DomainConstants.ADJUST_PENDING, group.status());
        assertEquals(0, record.getBeforeAmount().compareTo(new BigDecimal("20000.00")));
        assertEquals(0, record.getAfterAmount().compareTo(new BigDecimal("23000.00")));
        verify(auditService).log(eq("ADJUST_SUBMIT"), eq("BUDGET_ADJUSTMENT"), anyString(),
                any(), anyMap());
    }

    @Test
    void approveRejectsNonPendingRecord() {
        BudgetAdjustment record = pendingRecord(DomainConstants.ADJUST_DRAFT);
        when(adjustmentRepository.findById(7L)).thenReturn(Optional.of(record));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(7L, null));

        assertEquals("INVALID_STATUS_TRANSITION", ex.getCode());
    }

    @Test
    void rejectRequiresRemark() {
        BudgetAdjustment record = pendingRecord(DomainConstants.ADJUST_PENDING);
        when(adjustmentRepository.findById(8L)).thenReturn(Optional.of(record));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reject(8L, new RejectAdjustmentRequest("   ")));

        assertEquals("VALIDATION_ERROR", ex.getCode());
    }

    private BudgetAdjustment pendingRecord(String status) {
        BudgetAdjustment record = new BudgetAdjustment();
        record.setAdjustId(status.equals(DomainConstants.ADJUST_DRAFT) ? 7L : 8L);
        record.setProjectId("R27001");
        record.setSubjectCode("SAMPLE");
        record.setAdjustType(DomainConstants.ADJUST_BASELINE);
        record.setBeforeAmount(new BigDecimal("20000.00"));
        record.setAfterAmount(new BigDecimal("23000.00"));
        record.setDelta(new BigDecimal("3000.00"));
        record.setReason("补录");
        record.setStatus(status);
        record.setOperator("finance");
        record.setOperatedAt(LocalDateTime.now());
        return record;
    }

    private void stubProject() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setProjectName("测试项目");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
    }

    private void stubSubject(String code) {
        Subject subject = new Subject();
        subject.setSubjectCode(code);
        subject.setSubjectName(code);
        subject.setEnabled(true);
        when(subjectRepository.findById(code)).thenReturn(Optional.of(subject));
    }

    private final AtomicLong idGenerator = new AtomicLong(10L);
    private final List<BudgetAdjustment> savedRecords = new java.util.ArrayList<>();

    private void stubSaves() {
        when(adjustmentRepository.save(any())).thenAnswer(invocation -> {
            BudgetAdjustment record = invocation.getArgument(0);
            if (record.getAdjustId() == null) {
                record.setAdjustId(idGenerator.getAndIncrement());
                savedRecords.add(record);
            }
            return record;
        });
    }

    private BudgetAdjustment saved(int index) {
        return savedRecords.get(index);
    }
    @Test
    void createRejectsSettlementLockedProjectWith409() {
        stubProject();
        org.mockito.Mockito.doThrow(BusinessException.conflict("SETTLEMENT_LOCKED",
                        "项目已锁定结算，需先重开结算"))
                .when(settlementService).ensureNotLocked("R27001");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(new CreateAdjustmentRequest("R27001",
                        DomainConstants.ADJUST_CHANGE, "SAMPLE", null, null, null,
                        new BigDecimal("3000.00"), "客户追加需求", null)));

        assertEquals("SETTLEMENT_LOCKED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        assertEquals("项目已锁定结算，需先重开结算", ex.getMessage());
        verify(adjustmentRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void groupActionsRejectSettlementLockedProjectWith409() {
        BudgetAdjustment record = pendingRecord(DomainConstants.ADJUST_DRAFT);
        when(adjustmentRepository.findById(7L)).thenReturn(Optional.of(record));
        org.mockito.Mockito.doThrow(BusinessException.conflict("SETTLEMENT_LOCKED",
                        "项目已锁定结算，需先重开结算"))
                .when(settlementService).ensureNotLocked("R27001");

        BusinessException submit = assertThrows(BusinessException.class,
                () -> service.submit(7L));
        BusinessException approve = assertThrows(BusinessException.class,
                () -> service.approve(7L, null));
        BusinessException reject = assertThrows(BusinessException.class,
                () -> service.reject(7L, new RejectAdjustmentRequest("退回")));

        for (BusinessException ex : List.of(submit, approve, reject)) {
            assertEquals("SETTLEMENT_LOCKED", ex.getCode());
            assertEquals(409, ex.getStatus().value());
            assertEquals("项目已锁定结算，需先重开结算", ex.getMessage());
        }
        verify(adjustmentRepository, org.mockito.Mockito.never()).saveAll(any());
    }

}
