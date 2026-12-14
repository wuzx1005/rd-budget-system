package com.rdbudget.service;

import com.rdbudget.dto.DashboardSummary;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.ProjectRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class DashboardService {

    private final ProjectRepository projectRepository;
    private final BudgetBaselineRepository baselineRepository;

    public DashboardService(ProjectRepository projectRepository, BudgetBaselineRepository baselineRepository) {
        this.projectRepository = projectRepository;
        this.baselineRepository = baselineRepository;
    }

    public DashboardSummary summary() {
        BigDecimal approvedTotal = baselineRepository.sumApprovedTotal();
        if (approvedTotal == null) {
            approvedTotal = BigDecimal.ZERO;
        }
        return new DashboardSummary(projectRepository.count(), approvedTotal, approvedTotal, 0L);
    }
}
