package com.rdbudget.controller;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ProjectDtos;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.SettlementDtos.EwpProjectDto;
import com.rdbudget.dto.SettlementDtos.EwpProjectsDto;
import com.rdbudget.dto.SettlementDtos.ReopenSettlementRequest;
import com.rdbudget.dto.SettlementDtos.SettlementDetailDto;
import com.rdbudget.dto.SettlementDtos.SettlementDetailItem;
import com.rdbudget.dto.SettlementDtos.SettlementSummaryDto;
import com.rdbudget.entity.Project;
import com.rdbudget.repository.SysUserRepository;
import com.rdbudget.security.JwtAuthFilter;
import com.rdbudget.security.JwtService;
import com.rdbudget.security.RestAuthHandlers;
import com.rdbudget.service.SettlementService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SettlementController.class)
@AutoConfigureMockMvc
@Import({com.rdbudget.config.SecurityConfig.class, RestAuthHandlers.class, JwtAuthFilter.class})
class SettlementControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockBean
    private SettlementService settlementService;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private SysUserRepository sysUserRepository;

    private SettlementDetailDto detail(Long id, String projectStatus, boolean effective) {
        return new SettlementDetailDto(id, "R27001", "智能终端研发项目",
                new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                new BigDecimal("120000.00"), new BigDecimal("140000.00"),
                new BigDecimal("-20000.00"), "pmo", LocalDateTime.of(2026, 12, 15, 11, 0),
                projectStatus, effective,
                List.of(new SettlementDetailItem("SAMPLE", "样机费",
                        new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                        new BigDecimal("120000.00"), new BigDecimal("30000.00"),
                        new BigDecimal("140000.00"), new BigDecimal("-20000.00"))));
    }

    private SettlementSummaryDto summary(Long id, boolean effective) {
        return new SettlementSummaryDto(id, "R27001", "智能终端研发项目",
                new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                new BigDecimal("120000.00"), new BigDecimal("140000.00"),
                new BigDecimal("-20000.00"), "pmo", LocalDateTime.of(2026, 12, 15, 11, 0),
                "已结算", effective);
    }

    @Test
    void settlementEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/settlements/ewp-projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void nonAdminOrPmoRolesReceive403() throws Exception {
        mockMvc.perform(get("/api/settlements/ewp-projects")
                        .with(user("finance").roles("FINANCE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("无权限"));
        mockMvc.perform(post("/api/projects/R27001/mark-pending-settlement")
                        .with(user("auditor").roles("AUDITOR")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/projects/R27001/settlements")
                        .with(user("pm").roles("PM")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/settlements")
                        .with(user("applicant").roles("APPLICANT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/settlements/1")
                        .with(user("fin_lead").roles("FIN_LEAD")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/settlements/1/reopen")
                        .with(user("finance").roles("FINANCE")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(settlementService);
    }

    @Test
    void adminAndPmoRolesAreAllowed() throws Exception {
        when(settlementService.listEwpProjects()).thenReturn(new EwpProjectsDto(List.of(
                new EwpProjectDto("R27001", "智能终端研发项目", "EWP", "待结算",
                        null, null, null))));

        mockMvc.perform(get("/api/settlements/ewp-projects")
                        .with(user("pmo").roles("PMO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].projectId").value("R27001"))
                .andExpect(jsonPath("$.items[0].status").value("待结算"));

        mockMvc.perform(get("/api/settlements/ewp-projects")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void ewpProjectsReturnsLatestSettlementSummary() throws Exception {
        when(settlementService.listEwpProjects()).thenReturn(new EwpProjectsDto(List.of(
                new EwpProjectDto("R27001", "智能终端研发项目", "EWP", "已结算",
                        9L, LocalDateTime.of(2026, 12, 15, 11, 0), new BigDecimal("40000.00")))));

        mockMvc.perform(get("/api/settlements/ewp-projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].currentNode").value("EWP"))
                .andExpect(jsonPath("$.items[0].latestSettlementId").value(9))
                .andExpect(jsonPath("$.items[0].latestBalance").value(40000.0));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void markPendingSettlementReturnsUpdatedProject() throws Exception {
        Project project = new Project();
        project.setProjectId("R27001");
        project.setProjectName("智能终端研发项目");
        project.setCurrentNode("EWP");
        project.setStatus("待结算");
        ProjectDto dto = ProjectDtos.toDto(project);
        when(settlementService.markPendingSettlement("R27001")).thenReturn(dto);

        mockMvc.perform(post("/api/projects/R27001/mark-pending-settlement"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value("R27001"))
                .andExpect(jsonPath("$.status").value("待结算"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void markPendingSettlementReturns409OnEwpRequired() throws Exception {
        when(settlementService.markPendingSettlement("R27001"))
                .thenThrow(BusinessException.conflict("EWP_REQUIRED",
                        "仅当前节点为 EWP 的项目可标记待结算"));

        mockMvc.perform(post("/api/projects/R27001/mark-pending-settlement"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EWP_REQUIRED"))
                .andExpect(jsonPath("$.message").value("仅当前节点为 EWP 的项目可标记待结算"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void createSettlementReturns201Detail() throws Exception {
        when(settlementService.createSettlement("R27001")).thenReturn(detail(1L, "已结算", true));

        mockMvc.perform(post("/api/projects/R27001/settlements"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.settlementId").value(1))
                .andExpect(jsonPath("$.projectId").value("R27001"))
                .andExpect(jsonPath("$.projectStatus").value("已结算"))
                .andExpect(jsonPath("$.effective").value(true))
                .andExpect(jsonPath("$.details[0].subjectCode").value("SAMPLE"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void createSettlementReturns409WhenNotPending() throws Exception {
        when(settlementService.createSettlement("R27001"))
                .thenThrow(BusinessException.conflict("INVALID_STATUS_TRANSITION",
                        "仅待结算项目可生成结算单"));

        mockMvc.perform(post("/api/projects/R27001/settlements"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"))
                .andExpect(jsonPath("$.message").value("仅待结算项目可生成结算单"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void listSettlementsReturnsPageAndForwardsFilters() throws Exception {
        when(settlementService.listSettlements("R27001", 2, 20))
                .thenReturn(new PageResult<>(List.of(summary(1L, true)), 1, 2, 20));

        mockMvc.perform(get("/api/settlements")
                        .param("projectId", "R27001")
                        .param("page", "2")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].settlementId").value(1))
                .andExpect(jsonPath("$.items[0].effective").value(true))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(20));

        verify(settlementService).listSettlements("R27001", 2, 20);
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void listSettlementsUsesDefaultPaging() throws Exception {
        when(settlementService.listSettlements(null, 1, 10))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 10));

        mockMvc.perform(get("/api/settlements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        verify(settlementService).listSettlements(null, 1, 10);
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void settlementDetailReturns200And404() throws Exception {
        when(settlementService.getSettlement(1L)).thenReturn(detail(1L, "已结算", true));
        when(settlementService.getSettlement(99L))
                .thenThrow(BusinessException.notFound("SETTLEMENT_NOT_FOUND", "结算单不存在"));

        mockMvc.perform(get("/api/settlements/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementId").value(1))
                .andExpect(jsonPath("$.details[0].actualTotal").value(140000.0));

        mockMvc.perform(get("/api/settlements/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("结算单不存在"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void reopenSettlementPassesRemarkAndReturnsReopenedDetail() throws Exception {
        when(settlementService.reopenSettlement(eq(1L), any(ReopenSettlementRequest.class)))
                .thenReturn(detail(1L, "进行中", false));

        mockMvc.perform(post("/api/settlements/1/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"需要补充材料\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectStatus").value("进行中"))
                .andExpect(jsonPath("$.effective").value(false));

        ArgumentCaptor<ReopenSettlementRequest> captor =
                ArgumentCaptor.forClass(ReopenSettlementRequest.class);
        verify(settlementService).reopenSettlement(eq(1L), captor.capture());
        assertEquals("需要补充材料", captor.getValue().remark());
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void reopenSettlementAllowsMissingBody() throws Exception {
        when(settlementService.reopenSettlement(eq(1L), eq(null)))
                .thenReturn(detail(1L, "进行中", false));

        mockMvc.perform(post("/api/settlements/1/reopen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectStatus").value("进行中"));

        ArgumentCaptor<ReopenSettlementRequest> captor =
                ArgumentCaptor.forClass(ReopenSettlementRequest.class);
        verify(settlementService).reopenSettlement(eq(1L), captor.capture());
        assertNull(captor.getValue());
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void reopenSettlementReturns409WhenNotActive() throws Exception {
        when(settlementService.reopenSettlement(eq(2L), any()))
                .thenThrow(BusinessException.conflict("SETTLEMENT_NOT_ACTIVE",
                        "仅当前生效结算单可重开"));

        mockMvc.perform(post("/api/settlements/2/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"重开\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_NOT_ACTIVE"))
                .andExpect(jsonPath("$.message").value("仅当前生效结算单可重开"));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void settlementRecordsAreReadOnlyAndRejectUpdateDeleteMethods() throws Exception {
        mockMvc.perform(put("/api/settlements/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mockMvc.perform(patch("/api/settlements/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mockMvc.perform(delete("/api/settlements/1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        verifyNoInteractions(settlementService);
    }
}
