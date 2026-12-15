package com.rdbudget.dto;

import java.math.BigDecimal;
import java.util.List;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record ReportFilters(
            String projectId,
            String subjectCode,
            String phase,
            String month) {
    }

    public record ReportSummary(
            BigDecimal budgetTotal,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudgetTotal,
            BigDecimal occupiedTotal,
            BigDecimal incurredTotal,
            BigDecimal availableTotal,
            int overBudgetSubjectCount) {
    }

    public record ReportItem(
            String projectId,
            String projectName,
            String subjectCode,
            String subjectName,
            BigDecimal budgetAmount,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudget,
            BigDecimal occupied,
            BigDecimal incurred,
            BigDecimal available,
            BigDecimal executionRate,
            boolean highlight) {
    }

    public record ReportResponse(
            ReportFilters filters,
            BigDecimal threshold,
            ReportSummary summary,
            List<ReportItem> items) {
    }
}
