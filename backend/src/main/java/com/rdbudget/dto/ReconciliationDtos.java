package com.rdbudget.dto;

import java.math.BigDecimal;
import java.util.List;

public final class ReconciliationDtos {

    private ReconciliationDtos() {
    }

    public record ReconciliationDto(
            String projectId,
            String projectName,
            Integer version,
            String versionLabel,
            BigDecimal capRatio,
            List<Item> items,
            Totals totals) {

        public record Item(
                String subjectCode,
                String subjectName,
                BigDecimal baselineCompany,
                BigDecimal customerBaseline,
                BigDecimal baselineTotal,
                BigDecimal adjustmentTotal,
                BigDecimal adjustedBudget,
                BigDecimal occupied,
                BigDecimal incurred,
                BigDecimal balance,
                long approvedAdjustCount,
                long pendingAdjustCount,
                String varianceNote) {
        }

        public record Totals(
                BigDecimal baselineCompany,
                BigDecimal customerBaseline,
                BigDecimal baselineTotal,
                BigDecimal adjustmentTotal,
                BigDecimal adjustedBudget,
                BigDecimal occupied,
                BigDecimal incurred,
                BigDecimal balance) {
        }
    }
}
