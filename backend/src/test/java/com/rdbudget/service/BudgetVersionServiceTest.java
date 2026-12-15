package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.BudgetDtos.EntryRequest;
import com.rdbudget.dto.BudgetDtos.LineDto;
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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetVersionServiceTest {

    @Mock
    private BudgetVersionRepository versionRepository;
    @Mock
    private BudgetBaselineRepository baselineRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private ObjectMapper objectMapper;
    @Mock
    private SettlementService settlementService;

    @InjectMocks
    private BudgetVersionService service;

    @Test
    void createVersionRejectsProjectNotInitiated() {
        Project project = new Project();
        project.setProjectId("R27999");
        project.setStatus("未立项");
        when(projectRepository.findById("R27999")).thenReturn(Optional.of(project));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createVersion("R27999"));

        assertEquals("PROJECT_NOT_INITIATED", ex.getCode());
        assertEquals("项目未立项", ex.getMessage());
    }

    @Test
    void saveLinesRejectsDuplicateDimension() {
        BudgetVersion version = new BudgetVersion();
        version.setId(1L);
        version.setProjectId("R27001");
        version.setVersion(1);
        version.setStatus(DomainConstants.BUDGET_DRAFT);

        Project project = new Project();
        project.setProjectId("R27001");
        project.setStatus("立项完成");

        when(versionRepository.findById(1L)).thenReturn(Optional.of(version));
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        when(subjectRepository.existsById("HR")).thenReturn(true);

        SaveLinesRequest request = new SaveLinesRequest("2026-01", "公司承担", List.of(
                new EntryRequest("HR", "KO-TR4", new BigDecimal("100")),
                new EntryRequest("HR", "KO-TR4", new BigDecimal("200"))));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.saveLines(1L, request));

        assertEquals("DUPLICATE_DIMENSION", ex.getCode());
    }

    @Test
    void budgetEligibilityRequiresInitiatedStatus() {
        assertEquals(true, DomainConstants.isBudgetEligible("立项完成"));
        assertEquals(true, DomainConstants.isBudgetEligible("开发中"));
        assertEquals(false, DomainConstants.isBudgetEligible("未立项"));
        assertEquals(false, DomainConstants.isBudgetEligible("立项中"));
        assertEquals("V2.0", DomainConstants.versionLabel(2));
    }

    @Test
    void savesAndEchoesTwoLevelGridAcrossPhasesAndMonths() {
        List<BudgetBaseline> store = new ArrayList<>();
        BudgetVersion version = draftVersion(1L, "R27001", 1);
        stubVersionStore(store, version);

        VersionDto afterFirst = service.saveLines(1L, new SaveLinesRequest("2026-01", "公司承担", List.of(
                new EntryRequest("SAMPLE", "KO-TR4", new BigDecimal("120000")),
                new EntryRequest("HR", "KO-TR4", new BigDecimal("50000")))));
        assertEquals(2, afterFirst.lines().size());

        VersionDto afterSecond = service.saveLines(1L, new SaveLinesRequest("2026-05", "公司承担", List.of(
                new EntryRequest("SAMPLE", "TR4-T0", new BigDecimal("30000")))));
        assertEquals(3, afterSecond.lines().size());
        assertEquals(0, new BigDecimal("200000").compareTo(afterSecond.totalAmount()));

        LineDto maySample = afterSecond.lines().stream()
                .filter(line -> "SAMPLE".equals(line.subjectCode()) && "TR4-T0".equals(line.phase()))
                .findFirst().orElseThrow();
        assertEquals("2026-05", maySample.month());
        assertEquals("公司承担", maySample.bearParty());
        assertEquals(0, new BigDecimal("30000").compareTo(maySample.amount()));

        LineDto janSample = afterSecond.lines().stream()
                .filter(line -> "SAMPLE".equals(line.subjectCode()) && "KO-TR4".equals(line.phase()))
                .findFirst().orElseThrow();
        assertEquals("2026-01", janSample.month());

        VersionDto afterClientSlice = service.saveLines(1L, new SaveLinesRequest("2026-05", "客户承担", List.of(
                new EntryRequest("SAMPLE", "TR4-T0", new BigDecimal("10000")))));
        assertEquals(4, afterClientSlice.lines().size());
        assertEquals(0, new BigDecimal("210000").compareTo(afterClientSlice.totalAmount()));
    }

    @Test
    void newVersionSnapshotsAllPhaseMonthLinesFromEffectiveVersion() {
        List<BudgetBaseline> effectiveStore = new ArrayList<>();
        effectiveStore.add(line("R27001", 1, "SAMPLE", "KO-TR4", "2026-01", "公司承担", "120000"));
        effectiveStore.add(line("R27001", 1, "HR", "KO-TR4", "2026-01", "公司承担", "50000"));
        effectiveStore.add(line("R27001", 1, "SAMPLE", "TR4-T0", "2026-05", "客户承担", "30000"));

        BudgetVersion v1 = draftVersion(1L, "R27001", 1);
        v1.setStatus(DomainConstants.BUDGET_APPROVED);

        Project project = new Project();
        project.setProjectId("R27001");
        project.setStatus("立项完成");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        when(versionRepository.existsByProjectIdAndStatusIn(anyString(), any())).thenReturn(false);
        when(versionRepository.findMaxVersion("R27001")).thenReturn(1);
        when(versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(anyString(), any()))
                .thenReturn(Optional.of(v1));
        when(versionRepository.save(any(BudgetVersion.class))).thenAnswer(inv -> {
            BudgetVersion saved = inv.getArgument(0);
            saved.setId(2L);
            return saved;
        });
        when(baselineRepository.findByProjectIdAndVersionOrderBySubjectCodeAscPhaseAscMonthAscBearPartyAsc(
                "R27001", 1)).thenReturn(effectiveStore);
        when(baselineRepository.sumAmount("R27001", 2)).thenReturn(BigDecimal.ZERO);
        when(baselineRepository.countLines("R27001", 2)).thenReturn(0L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BudgetBaseline>> captor = ArgumentCaptor.forClass(List.class);

        VersionDto created = service.createVersion("R27001");

        verify(baselineRepository).saveAll(captor.capture());
        List<BudgetBaseline> copies = captor.getValue();
        assertEquals(3, copies.size());
        assertEquals("V2.0", created.versionLabel());
        assertEquals("草稿", created.status());
        assertEquals(List.of("SAMPLE|KO-TR4|2026-01", "HR|KO-TR4|2026-01", "SAMPLE|TR4-T0|2026-05"),
                copies.stream().map(b -> b.getSubjectCode() + "|" + b.getPhase() + "|" + b.getMonth()).toList());
        copies.forEach(copy -> {
            assertEquals(2, copy.getVersion());
            assertEquals("SNAPSHOT", copy.getSource());
            assertEquals(DomainConstants.BUDGET_DRAFT, copy.getStatus());
        });
        assertEquals(0, new BigDecimal("120000").compareTo(copies.get(0).getAmount()));
    }

    private void stubVersionStore(List<BudgetBaseline> store, BudgetVersion version) {
        when(versionRepository.findById(version.getId())).thenReturn(Optional.of(version));
        Project project = new Project();
        project.setProjectId(version.getProjectId());
        project.setProjectName("R27001 智能终端研发项目");
        project.setStatus("立项完成");
        when(projectRepository.findById(version.getProjectId())).thenReturn(Optional.of(project));
        when(subjectRepository.existsById(anyString())).thenReturn(true);

        lenient().doAnswer(inv -> {
            String projectId = inv.getArgument(0);
            int ver = inv.getArgument(1);
            String month = inv.getArgument(2);
            String bearParty = inv.getArgument(3);
            store.removeIf(b -> b.getProjectId().equals(projectId) && b.getVersion() == ver
                    && b.getMonth().equals(month) && b.getBearParty().equals(bearParty));
            return null;
        }).when(baselineRepository).deleteSlice(anyString(), anyInt(), anyString(), anyString());

        lenient().when(baselineRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<BudgetBaseline> rows = inv.getArgument(0);
            long nextId = store.size() + 1L;
            for (BudgetBaseline row : rows) {
                if (row.getBudgetId() == null) {
                    row.setBudgetId(nextId++);
                }
                store.add(row);
            }
            return store;
        });

        lenient().when(baselineRepository
                        .findByProjectIdAndVersionOrderBySubjectCodeAscPhaseAscMonthAscBearPartyAsc(
                                anyString(), anyInt()))
                .thenAnswer(inv -> {
                    String projectId = inv.getArgument(0);
                    int ver = inv.getArgument(1);
                    return store.stream()
                            .filter(b -> b.getProjectId().equals(projectId) && b.getVersion() == ver)
                            .sorted(Comparator.comparing(BudgetBaseline::getSubjectCode)
                                    .thenComparing(BudgetBaseline::getPhase)
                                    .thenComparing(BudgetBaseline::getMonth)
                                    .thenComparing(BudgetBaseline::getBearParty))
                            .toList();
                });

        lenient().when(baselineRepository.sumAmount(anyString(), anyInt())).thenAnswer(inv -> {
            String projectId = inv.getArgument(0);
            int ver = inv.getArgument(1);
            return store.stream()
                    .filter(b -> b.getProjectId().equals(projectId) && b.getVersion() == ver)
                    .map(BudgetBaseline::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        });

        lenient().when(baselineRepository.countLines(anyString(), anyInt())).thenAnswer(inv -> {
            String projectId = inv.getArgument(0);
            int ver = inv.getArgument(1);
            return store.stream()
                    .filter(b -> b.getProjectId().equals(projectId) && b.getVersion() == ver)
                    .count();
        });

        lenient().when(subjectRepository.findAllById(any())).thenAnswer(inv -> {
            Iterable<String> codes = inv.getArgument(0);
            List<Subject> subjects = new ArrayList<>();
            for (String code : codes) {
                Subject subject = new Subject();
                subject.setSubjectCode(code);
                subject.setSubjectName(code);
                subjects.add(subject);
            }
            return subjects;
        });
    }

    private BudgetVersion draftVersion(Long id, String projectId, int versionNo) {
        BudgetVersion version = new BudgetVersion();
        version.setId(id);
        version.setProjectId(projectId);
        version.setVersion(versionNo);
        version.setStatus(DomainConstants.BUDGET_DRAFT);
        version.setCreatedAt(LocalDateTime.now());
        return version;
    }

    private BudgetBaseline line(String projectId, int version, String subjectCode, String phase,
                                String month, String bearParty, String amount) {
        BudgetBaseline row = new BudgetBaseline();
        row.setProjectId(projectId);
        row.setVersion(version);
        row.setSubjectCode(subjectCode);
        row.setPhase(phase);
        row.setMonth(month);
        row.setBearParty(bearParty);
        row.setAmount(new BigDecimal(amount));
        row.setStatus(DomainConstants.BUDGET_APPROVED);
        row.setSource("MANUAL");
        row.setCreatedAt(LocalDateTime.now());
        return row;
    }
    @Test
    void createVersionRejectsSettlementLockedProjectWith409() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setStatus("待结算");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        org.mockito.Mockito.doThrow(BusinessException.conflict("SETTLEMENT_LOCKED",
                        "项目已锁定结算，需先重开结算"))
                .when(settlementService).ensureNotLocked("R27001");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createVersion("R27001"));

        assertEquals("SETTLEMENT_LOCKED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        assertEquals("项目已锁定结算，需先重开结算", ex.getMessage());
        verify(versionRepository, org.mockito.Mockito.never()).save(any(BudgetVersion.class));
    }

    @Test
    void allVersionWriteMethodsRejectSettlementLockedProjectWith409() {
        BudgetVersion draft = draftVersion(1L, "R27001", 1);
        BudgetVersion review = draftVersion(2L, "R27001", 2);
        review.setStatus(DomainConstants.BUDGET_IN_REVIEW);
        when(versionRepository.findById(1L)).thenReturn(Optional.of(draft));
        when(versionRepository.findById(2L)).thenReturn(Optional.of(review));
        org.mockito.Mockito.doThrow(BusinessException.conflict("SETTLEMENT_LOCKED",
                        "项目已锁定结算，需先重开结算"))
                .when(settlementService).ensureNotLocked("R27001");

        BusinessException saveLines = assertThrows(BusinessException.class,
                () -> service.saveLines(1L, new SaveLinesRequest("2026-01", "公司承担",
                        List.of(new EntryRequest("SAMPLE", "KO-TR4", new BigDecimal("100"))))));
        BusinessException submit = assertThrows(BusinessException.class,
                () -> service.submit(1L));
        BusinessException approve = assertThrows(BusinessException.class,
                () -> service.approve(2L, null));
        BusinessException returnToDraft = assertThrows(BusinessException.class,
                () -> service.returnToDraft(2L, null));

        for (BusinessException ex : List.of(saveLines, submit, approve, returnToDraft)) {
            assertEquals("SETTLEMENT_LOCKED", ex.getCode());
            assertEquals(409, ex.getStatus().value());
            assertEquals("项目已锁定结算，需先重开结算", ex.getMessage());
        }
        verify(versionRepository, org.mockito.Mockito.never()).save(any(BudgetVersion.class));
    }

}
