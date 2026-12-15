package com.rdbudget.controller;

import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.SettlementDtos.EwpProjectsDto;
import com.rdbudget.dto.SettlementDtos.ReopenSettlementRequest;
import com.rdbudget.dto.SettlementDtos.SettlementDetailDto;
import com.rdbudget.dto.SettlementDtos.SettlementSummaryDto;
import com.rdbudget.service.SettlementService;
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
public class SettlementController {

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @GetMapping("/settlements/ewp-projects")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public EwpProjectsDto ewpProjects() {
        return settlementService.listEwpProjects();
    }

    @PostMapping("/projects/{projectId}/mark-pending-settlement")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public ProjectDto markPendingSettlement(@PathVariable String projectId) {
        return settlementService.markPendingSettlement(projectId);
    }

    @PostMapping("/projects/{projectId}/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public SettlementDetailDto createSettlement(@PathVariable String projectId) {
        return settlementService.createSettlement(projectId);
    }

    @GetMapping("/settlements")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public PageResult<SettlementSummaryDto> listSettlements(
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return settlementService.listSettlements(projectId, page, size);
    }

    @GetMapping("/settlements/{settlementId}")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public SettlementDetailDto settlementDetail(@PathVariable Long settlementId) {
        return settlementService.getSettlement(settlementId);
    }

    @PostMapping("/settlements/{settlementId}/reopen")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public SettlementDetailDto reopen(@PathVariable Long settlementId,
                                      @RequestBody(required = false) ReopenSettlementRequest request) {
        return settlementService.reopenSettlement(settlementId, request);
    }
}
