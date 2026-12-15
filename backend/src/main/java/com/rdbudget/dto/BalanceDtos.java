package com.rdbudget.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class BalanceDtos {

    private BalanceDtos() {
    }

    public record BalanceDto(
            String projectId,
            String subjectCode,
            String subjectName,
            Integer version,
            String versionLabel,
            BigDecimal baseline,
            BigDecimal baselineCompany,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudget,
            BigDecimal customerBaseline,
            BigDecimal occupied,
            BigDecimal incurred,
            BigDecimal used,
            BigDecimal available,
            BigDecimal overSpent,
            boolean overSpentFlag) {
    }

    public record ProjectBalancesDto(
            String projectId,
            Integer version,
            String versionLabel,
            List<Item> items) {

        public record Item(
                String subjectCode,
                String subjectName,
                BigDecimal baseline,
                BigDecimal baselineCompany,
                BigDecimal adjustmentTotal,
                BigDecimal adjustedBudget,
                BigDecimal customerBaseline,
                BigDecimal occupied,
                BigDecimal incurred,
                BigDecimal used,
                BigDecimal available,
                BigDecimal overSpent,
                boolean overSpentFlag) {
        }
    }

    public record BalanceDrilldownDto(
            String projectId,
            String subjectCode,
            String subjectName,
            Integer version,
            String versionLabel,
            BigDecimal baseline,
            BigDecimal baselineCompany,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudget,
            BigDecimal customerBaseline,
            BigDecimal occupied,
            BigDecimal incurred,
            BigDecimal used,
            BigDecimal available,
            BigDecimal overSpent,
            boolean overSpentFlag,
            List<OccupiedItem> occupiedItems,
            List<IncurredItem> incurredItems,
            BigDecimal occupiedTotal,
            BigDecimal incurredTotal) {

        public record OccupiedItem(
                Long requestId,
                BigDecimal amount,
                String status,
                String applicant,
                String dept,
                LocalDateTime createdAt,
                LocalDateTime approvedAt) {
        }

        public record IncurredItem(
                Long requestId,
                BigDecimal amount,
                String status,
                String applicant,
                String dept,
                LocalDateTime createdAt,
                LocalDateTime paidAt) {
        }
    }
}
