package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.BudgetDtos.EntryRequest;
import com.rdbudget.dto.BudgetDtos.SaveLinesRequest;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Project;
import com.rdbudget.repository.AuditLogRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
}
