package com.rdbudget.controller;

import com.rdbudget.common.BusinessException;
import com.rdbudget.repository.SysUserRepository;
import com.rdbudget.security.JwtAuthFilter;
import com.rdbudget.security.JwtService;
import com.rdbudget.security.RestAuthHandlers;
import com.rdbudget.service.BudgetAdjustmentService;
import com.rdbudget.service.BudgetVersionService;
import com.rdbudget.service.ProjectService;
import com.rdbudget.service.ReconciliationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ProjectController.class, BudgetController.class,
        BudgetAdjustmentController.class})
@AutoConfigureMockMvc
@Import({com.rdbudget.config.SecurityConfig.class, RestAuthHandlers.class, JwtAuthFilter.class})
class SettlementLockControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @MockBean
    private ProjectService projectService;
    @MockBean
    private BudgetVersionService budgetVersionService;
    @MockBean
    private BudgetAdjustmentService budgetAdjustmentService;
    @MockBean
    private ReconciliationService reconciliationService;
    @MockBean
    private JwtService jwtService;
    @MockBean
    private SysUserRepository sysUserRepository;

    private BusinessException locked() {
        return BusinessException.conflict("SETTLEMENT_LOCKED", "项目已锁定结算，需先重开结算");
    }

    private void expectLocked(org.springframework.test.web.servlet.ResultActions actions)
            throws Exception {
        actions.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETTLEMENT_LOCKED"))
                .andExpect(jsonPath("$.message").value("项目已锁定结算，需先重开结算"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void projectUpdateIsLocked() throws Exception {
        when(projectService.update(anyString(), any())).thenThrow(locked());

        expectLocked(mockMvc.perform(put("/api/projects/R27001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectName\":\"智能终端研发项目\",\"status\":\"进行中\"}")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void budgetVersionWritesAreLocked() throws Exception {
        when(budgetVersionService.createVersion("R27001")).thenThrow(locked());
        when(budgetVersionService.saveLines(anyLong(), any())).thenThrow(locked());
        when(budgetVersionService.submit(1L)).thenThrow(locked());
        when(budgetVersionService.approve(anyLong(), any())).thenThrow(locked());
        when(budgetVersionService.returnToDraft(anyLong(), any())).thenThrow(locked());

        expectLocked(mockMvc.perform(post("/api/projects/R27001/budget-versions")));

        expectLocked(mockMvc.perform(put("/api/budget-versions/1/lines")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"2026-01\",\"bearParty\":\"公司承担\","
                        + "\"entries\":[{\"subjectCode\":\"SAMPLE\",\"phase\":\"KO-TR4\","
                        + "\"amount\":1000}]}")));

        expectLocked(mockMvc.perform(post("/api/budget-versions/1/submit")));

        expectLocked(mockMvc.perform(post("/api/budget-versions/1/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")));

        expectLocked(mockMvc.perform(post("/api/budget-versions/1/return")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"remark\":\"退回修改\"}")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void budgetAdjustmentWritesAreLocked() throws Exception {
        when(budgetAdjustmentService.create(any())).thenThrow(locked());
        when(budgetAdjustmentService.submit(1L)).thenThrow(locked());
        when(budgetAdjustmentService.approve(anyLong(), any())).thenThrow(locked());
        when(budgetAdjustmentService.reject(anyLong(), any())).thenThrow(locked());

        expectLocked(mockMvc.perform(post("/api/budget-adjustments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectId\":\"R27001\",\"adjustType\":\"预算变更\","
                        + "\"subjectCode\":\"SAMPLE\",\"delta\":3000,"
                        + "\"reason\":\"客户追加\",\"evidenceDoc\":\"EV-001\"}")));

        expectLocked(mockMvc.perform(post("/api/budget-adjustments/1/submit")));

        expectLocked(mockMvc.perform(post("/api/budget-adjustments/1/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")));

        expectLocked(mockMvc.perform(post("/api/budget-adjustments/1/reject")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"remark\":\"退回\"}")));
    }
}
