package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.dto.ProjectDtos.ProjectCalendarDto;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.ProjectDtos.ProjectRequest;
import com.rdbudget.entity.Project;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private BudgetVersionRepository budgetVersionRepository;
    @Mock
    private SettlementService settlementService;

    @InjectMocks
    private ProjectService service;

    private ProjectRequest request(String level, String node, String status, String grade) {
        return new ProjectRequest("R28001", "测试项目", "Android", level, "华为", grade,
                LocalDate.of(2026, 1, 15), LocalDate.of(2026, 4, 30), LocalDate.of(2026, 7, 31),
                LocalDate.of(2026, 9, 30), LocalDate.of(2026, 12, 31), node, status);
    }

    @Test
    void rejectsIllegalProjectLevelWith400() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request("TR4", "TR4", "立项完成", "A")));
        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("项目等级不合法，仅支持 新平台/高难度定制/中等难度定制/低难度定制/纯衍生", ex.getMessage());

        BusinessException legacy = assertThrows(BusinessException.class,
                () -> service.create(request("S", "TR4", "立项完成", "A")));
        assertEquals("VALIDATION_ERROR", legacy.getCode());
    }

    @Test
    void acceptsAllLegalProjectLevels() {
        when(projectRepository.existsById("R28001")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        for (String level : List.of("新平台", "高难度定制", "中等难度定制", "低难度定制", "纯衍生")) {
            ProjectDto dto = service.create(request(level, "TR4", "立项完成", "A"));
            assertEquals(level, dto.projectLevel());
        }
    }

    @Test
    void acceptsAllLegalCustomerGrades() {
        when(projectRepository.existsById("R28001")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        for (String grade : List.of("S", "A", "B", "C", "D")) {
            ProjectDto dto = service.create(request("新平台", "TR4", "立项完成", grade));
            assertEquals(grade, dto.customerGrade());
        }
    }

    @Test
    void rejectsIllegalCurrentNodeWith400() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request("新平台", "KO", "立项完成", "A")));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("当前节点不合法，仅支持 Charter/TR3/TR4/TR4a/TR5/TR6/EWP", ex.getMessage());
    }

    @Test
    void rejectsIllegalCustomerGradeWith400() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(request("新平台", "TR4", "立项完成", "E")));

        assertEquals("VALIDATION_ERROR", ex.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("客户等级不合法，仅支持 S/A/B/C/D", ex.getMessage());
    }

    @Test
    void acceptsUninitiatedSentinelNodeOnlyForUninitiatedStatus() {
        BusinessException rejected = assertThrows(BusinessException.class,
                () -> service.create(request("新平台", "未立项", "立项完成", "A")));
        assertEquals("VALIDATION_ERROR", rejected.getCode());

        when(projectRepository.existsById("R28001")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));
        ProjectDto dto = service.create(request("中等难度定制", "未立项", "未立项", "A"));
        assertEquals("中等难度定制", dto.projectLevel());
        assertEquals("未立项", dto.currentNode());
    }

    @Test
    void createPersistsValidEnumsAndMilestoneDates() {
        when(projectRepository.existsById("R28001")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectDto dto = service.create(request("高难度定制", "TR4a", "立项完成", "S"));

        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(projectRepository).save(captor.capture());
        Project saved = captor.getValue();
        assertEquals("高难度定制", saved.getProjectLevel());
        assertEquals("S", saved.getCustomerGrade());
        assertEquals("TR4a", saved.getCurrentNode());
        assertEquals(LocalDate.of(2026, 4, 30), saved.getTr4Date());
        assertEquals(LocalDate.of(2026, 7, 31), saved.getT0Date());
        assertEquals(LocalDate.of(2026, 9, 30), saved.getTr5Date());
        assertEquals(LocalDate.of(2026, 4, 30), dto.tr4Date());
        assertEquals("TR4a", dto.currentNode());
    }

    @Test
    void phaseMonthsEndpointSplitsSeedProjectIntoFourGroups() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setCharterDate(LocalDate.of(2026, 1, 15));
        project.setTr4Date(LocalDate.of(2026, 4, 30));
        project.setT0Date(LocalDate.of(2026, 7, 31));
        project.setTr5Date(LocalDate.of(2026, 9, 30));
        project.setEwpDate(LocalDate.of(2026, 12, 31));
        project.setStatus("立项完成");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));

        ProjectCalendarDto calendar = service.getPhaseMonths("R27001");

        assertEquals("R27001", calendar.projectId());
        assertEquals(4, calendar.phases().size());
        assertEquals(List.of("2026-01", "2026-02", "2026-03", "2026-04"), calendar.phases().get(0).months());
        assertEquals(List.of("2026-10", "2026-11", "2026-12"), calendar.phases().get(3).months());
    }
    @Test
    void createAcceptsInProgressStatusAndRejectsSettlementStatuses() {
        when(projectRepository.existsById("R28001")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> inv.getArgument(0));

        ProjectDto dto = service.create(request("新平台", "EWP", "进行中", "A"));
        assertEquals("进行中", dto.status());
        assertEquals("EWP", dto.currentNode());

        BusinessException pending = assertThrows(BusinessException.class,
                () -> service.create(request("新平台", "EWP", "待结算", "A")));
        assertEquals("VALIDATION_ERROR", pending.getCode());
        assertEquals("项目状态不合法，仅支持 未立项/立项中/立项完成/开发中/进行中/已结项",
                pending.getMessage());

        BusinessException settled = assertThrows(BusinessException.class,
                () -> service.create(request("新平台", "EWP", "已结算", "A")));
        assertEquals("VALIDATION_ERROR", settled.getCode());
    }

    @Test
    void updateRejectsSettlementLockedProjectWith409() {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setStatus("已结算");
        when(projectRepository.findById("R27001")).thenReturn(Optional.of(project));
        org.mockito.Mockito.doThrow(BusinessException.conflict("SETTLEMENT_LOCKED",
                        "项目已锁定结算，需先重开结算"))
                .when(settlementService).ensureNotLocked("R27001");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update("R27001", request("新平台", "EWP", "进行中", "A")));

        assertEquals("SETTLEMENT_LOCKED", ex.getCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("项目已锁定结算，需先重开结算", ex.getMessage());
        verify(projectRepository, org.mockito.Mockito.never()).save(any(Project.class));
    }

}
