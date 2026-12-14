package com.rdbudget.dto;

import java.math.BigDecimal;

public record DashboardSummary(
        long projectCount,
        BigDecimal approvedBudgetTotal,
        BigDecimal availableBalanceTotal,
        long pendingCount) {
}
