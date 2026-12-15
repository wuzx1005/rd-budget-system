package com.rdbudget.controller;

import com.rdbudget.common.BusinessException;
import com.rdbudget.dto.ReportDtos.ReportFilters;
import com.rdbudget.dto.ReportDtos.ReportItem;
import com.rdbudget.dto.ReportDtos.ReportResponse;
import com.rdbudget.dto.ReportDtos.ReportSummary;
import com.rdbudget.repository.SysUserRepository;
import com.rdbudget.security.JwtAuthFilter;
import com.rdbudget.security.JwtService;
import com.rdbudget.security.RestAuthHandlers;
import com.rdbudget.service.ReportService;
import com.rdbudget.service.ReportService.ExcelExport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ReportController.class)
@AutoConfigureMockMvc
@Import({com.rdbudget.config.SecurityConfig.class, RestAuthHandlers.class, JwtAuthFilter.class})
class ReportControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockBean
    private ReportService reportService;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private SysUserRepository sysUserRepository;

    private ReportResponse sampleReport() {
        ReportItem item = new ReportItem("R27001", "智能终端研发项目", "SAMPLE", "样机费",
                new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                new BigDecimal("120000.00"), new BigDecimal("50000.00"),
                new BigDecimal("144000.00"), new BigDecimal("-74000.00"),
                new BigDecimal("1.2000"), true);
        ReportSummary summary = new ReportSummary(new BigDecimal("100000.00"),
                new BigDecimal("20000.00"), new BigDecimal("120000.00"),
                new BigDecimal("50000.00"), new BigDecimal("144000.00"),
                new BigDecimal("-74000.00"), 1);
        return new ReportResponse(new ReportFilters(null, null, null, null),
                new BigDecimal("1.00"), summary, List.of(item));
    }

    @Test
    void reportRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/reports/budget-execution"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @WithMockUser(username = "applicant", roles = "APPLICANT")
    void anyLoggedInRoleCanQueryReport() throws Exception {
        when(reportService.budgetExecution(null, null, null, null)).thenReturn(sampleReport());

        mockMvc.perform(get("/api/reports/budget-execution"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.threshold").value(1.00))
                .andExpect(jsonPath("$.summary.overBudgetSubjectCount").value(1))
                .andExpect(jsonPath("$.items[0].projectId").value("R27001"))
                .andExpect(jsonPath("$.items[0].subjectCode").value("SAMPLE"))
                .andExpect(jsonPath("$.items[0].highlight").value(true))
                .andExpect(jsonPath("$.items[0].executionRate").value(1.2));
    }

    @Test
    @WithMockUser(username = "pmo", roles = "PMO")
    void reportForwardsAllFilters() throws Exception {
        when(reportService.budgetExecution("R27001", "SAMPLE", "KO-TR4", "2026-03"))
                .thenReturn(sampleReport());

        mockMvc.perform(get("/api/reports/budget-execution")
                        .param("projectId", "R27001")
                        .param("subjectCode", "SAMPLE")
                        .param("phase", "KO-TR4")
                        .param("month", "2026-03"))
                .andExpect(status().isOk());

        verify(reportService).budgetExecution("R27001", "SAMPLE", "KO-TR4", "2026-03");
    }

    @Test
    @WithMockUser(username = "auditor", roles = "AUDITOR")
    void reportReturns400ForInvalidFilters() throws Exception {
        when(reportService.budgetExecution(null, null, "BAD", null))
                .thenThrow(BusinessException.badRequest("VALIDATION_ERROR",
                        "阶段不合法，仅支持 KO-TR4/TR4-T0/T0-TR5/TR5-维护"));

        mockMvc.perform(get("/api/reports/budget-execution").param("phase", "BAD"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message")
                        .value("阶段不合法，仅支持 KO-TR4/TR4-T0/T0-TR5/TR5-维护"));
    }

    @Test
    @WithMockUser(username = "auditor", roles = "AUDITOR")
    void reportReturns404ForMissingProjectOrSubject() throws Exception {
        when(reportService.budgetExecution("R99999", null, null, null))
                .thenThrow(BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
        when(reportService.budgetExecution(null, "NOPE", null, null))
                .thenThrow(BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在"));

        mockMvc.perform(get("/api/reports/budget-execution").param("projectId", "R99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("项目不存在"));

        mockMvc.perform(get("/api/reports/budget-execution").param("subjectCode", "NOPE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBJECT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("科目不存在"));
    }

    @Test
    @WithMockUser(username = "finance", roles = "FINANCE")
    void exportReturnsXlsxAttachmentWithFilters() throws Exception {
        byte[] bytes = new byte[]{1, 2, 3};
        when(reportService.exportExcel("R27001", "SAMPLE", "TR4-T0", "2026-05"))
                .thenReturn(new ExcelExport("budget-execution-report-20261215-110000.xlsx", bytes));

        mockMvc.perform(get("/api/reports/budget-execution/export")
                        .param("projectId", "R27001")
                        .param("subjectCode", "SAMPLE")
                        .param("phase", "TR4-T0")
                        .param("month", "2026-05"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"budget-execution-report-20261215-110000.xlsx\""))
                .andExpect(content().bytes(bytes));

        verify(reportService).exportExcel("R27001", "SAMPLE", "TR4-T0", "2026-05");
    }

    @Test
    @WithMockUser(username = "pm", roles = "PM")
    void exportReturns400JsonOnInvalidFilter() throws Exception {
        when(reportService.exportExcel(any(), any(), any(), any()))
                .thenThrow(BusinessException.badRequest("VALIDATION_ERROR", "月份格式应为 yyyy-MM"));

        mockMvc.perform(get("/api/reports/budget-execution/export").param("month", "2026-13"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("月份格式应为 yyyy-MM"));
    }
}
