package com.rdbudget.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class SettlementDtos {

    private SettlementDtos() {
    }

    public record EwpProjectDto(
            String projectId,
            String projectName,
            String currentNode,
            String status,
            Long latestSettlementId,
            LocalDateTime latestSettlementAt,
            BigDecimal latestBalance) {
    }

    public record EwpProjectsDto(List<EwpProjectDto> items) {
    }

    public record SettlementDetailItem(
            String subjectCode,
            String subjectName,
            BigDecimal budgetAmount,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudget,
            BigDecimal occupied,
            BigDecimal actualTotal,
            BigDecimal balance) {
    }

    public record SettlementSummaryDto(
            Long settlementId,
            String projectId,
            String projectName,
            BigDecimal budgetTotal,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudgetTotal,
            BigDecimal actualTotal,
            BigDecimal balance,
            String createdBy,
            LocalDateTime createdAt,
            String projectStatus,
            boolean effective) {
    }

    public record SettlementDetailDto(
            Long settlementId,
            String projectId,
            String projectName,
            BigDecimal budgetTotal,
            BigDecimal adjustmentTotal,
            BigDecimal adjustedBudgetTotal,
            BigDecimal actualTotal,
            BigDecimal balance,
            String createdBy,
            LocalDateTime createdAt,
            String projectStatus,
            boolean effective,
            List<SettlementDetailItem> details) {
    }

    public record ReopenSettlementRequest(String remark) {
    }
}
