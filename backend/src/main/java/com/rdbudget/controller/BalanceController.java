package com.rdbudget.controller;

import com.rdbudget.dto.BalanceDtos.BalanceDrilldownDto;
import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.dto.BalanceDtos.ProjectBalancesDto;
import com.rdbudget.service.BalanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class BalanceController {

    private final BalanceService balanceService;

    public BalanceController(BalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @GetMapping("/balances")
    @PreAuthorize("isAuthenticated()")
    public BalanceDto getBalance(@RequestParam String projectId, @RequestParam String subjectCode) {
        return balanceService.getBalance(projectId, subjectCode);
    }

    @GetMapping("/projects/{projectId}/balances")
    @PreAuthorize("isAuthenticated()")
    public ProjectBalancesDto projectBalances(@PathVariable String projectId) {
        return balanceService.projectBalances(projectId);
    }

    @GetMapping("/balances/drilldown")
    @PreAuthorize("isAuthenticated()")
    public BalanceDrilldownDto drilldown(@RequestParam String projectId,
                                         @RequestParam String subjectCode) {
        return balanceService.drilldown(projectId, subjectCode);
    }
}
