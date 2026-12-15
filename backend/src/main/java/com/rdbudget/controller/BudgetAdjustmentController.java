package com.rdbudget.controller;

import com.rdbudget.common.PageResult;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentBaselineDto;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentGroupDto;
import com.rdbudget.dto.AdjustmentDtos.AdjustmentRecordDto;
import com.rdbudget.dto.AdjustmentDtos.ApproveAdjustmentRequest;
import com.rdbudget.dto.AdjustmentDtos.CreateAdjustmentRequest;
import com.rdbudget.dto.AdjustmentDtos.RejectAdjustmentRequest;
import com.rdbudget.service.BudgetAdjustmentService;
import com.rdbudget.service.ReconciliationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class BudgetAdjustmentController {

    private final BudgetAdjustmentService budgetAdjustmentService;
    private final ReconciliationService reconciliationService;

    public BudgetAdjustmentController(BudgetAdjustmentService budgetAdjustmentService,
                                      ReconciliationService reconciliationService) {
        this.budgetAdjustmentService = budgetAdjustmentService;
        this.reconciliationService = reconciliationService;
    }

    @PostMapping("/budget-adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','APPLICANT','FIN_LEAD')")
    public AdjustmentGroupDto create(@Valid @RequestBody CreateAdjustmentRequest request) {
        return budgetAdjustmentService.create(request);
    }

    @PostMapping("/budget-adjustments/{adjustId}/submit")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','APPLICANT','FIN_LEAD')")
    public AdjustmentGroupDto submit(@PathVariable Long adjustId) {
        return budgetAdjustmentService.submit(adjustId);
    }

    @PostMapping("/budget-adjustments/{adjustId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public AdjustmentGroupDto approve(@PathVariable Long adjustId,
                                      @RequestBody(required = false) ApproveAdjustmentRequest request) {
        return budgetAdjustmentService.approve(adjustId, request);
    }

    @PostMapping("/budget-adjustments/{adjustId}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public AdjustmentGroupDto reject(@PathVariable Long adjustId,
                                     @Valid @RequestBody RejectAdjustmentRequest request) {
        return budgetAdjustmentService.reject(adjustId, request);
    }

    @GetMapping("/budget-adjustments")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','APPLICANT','FIN_LEAD','AUDITOR')")
    public PageResult<AdjustmentRecordDto> search(@RequestParam(required = false) String projectId,
                                                  @RequestParam(required = false) String subjectCode,
                                                  @RequestParam(required = false) String operator,
                                                  @RequestParam(required = false) String adjustType,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String from,
                                                  @RequestParam(required = false) String to,
                                                  @RequestParam(required = false) String order,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int size) {
        return budgetAdjustmentService.search(projectId, subjectCode, operator, adjustType,
                status, from, to, order, page, size);
    }

    @GetMapping("/budget-adjustments/{adjustId}")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','APPLICANT','FIN_LEAD','AUDITOR')")
    public AdjustmentGroupDto detail(@PathVariable Long adjustId) {
        return budgetAdjustmentService.detail(adjustId);
    }

    @GetMapping("/projects/{projectId}/adjustment-baseline")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','APPLICANT','FIN_LEAD')")
    public AdjustmentBaselineDto adjustmentBaseline(@PathVariable String projectId) {
        return reconciliationService.adjustmentBaseline(projectId);
    }
}
