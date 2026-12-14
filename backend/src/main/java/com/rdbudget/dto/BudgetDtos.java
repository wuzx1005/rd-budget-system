package com.rdbudget.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class BudgetDtos {

    private BudgetDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LineDto(
            Long budgetId,
            String subjectCode,
            String subjectName,
            String phase,
            String month,
            String bearParty,
            BigDecimal amount) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VersionDto(
            Long id,
            String projectId,
            String projectName,
            Integer version,
            String versionLabel,
            String status,
            BigDecimal totalAmount,
            Long lineCount,
            String approvedBy,
            LocalDateTime approvedAt,
            LocalDateTime createdAt,
            String lastReturnRemark,
            List<LineDto> lines) {
    }

    public record ProjectVersionsDto(
            String projectId,
            Integer effectiveVersion,
            String effectiveVersionLabel,
            List<VersionDto> items) {
    }

    public record EntryRequest(
            @NotBlank(message = "科目不能为空") String subjectCode,
            @NotBlank(message = "阶段不能为空") String phase,
            BigDecimal amount) {
    }

    public record SaveLinesRequest(
            @NotBlank(message = "月份不能为空") String month,
            @NotBlank(message = "承担方不能为空") String bearParty,
            @NotNull(message = "明细不能为空") @Valid List<EntryRequest> entries) {
    }

    public record ApproveRequest(String remark) {
    }

    public record ReturnRequest(@NotBlank(message = "驳回原因不能为空") String remark) {
    }
}
