package com.rdbudget.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class AdjustmentDtos {

    private AdjustmentDtos() {
    }

    public record CreateAdjustmentRequest(
            @NotBlank(message = "项目不能为空") String projectId,
            @NotBlank(message = "调整类型不能为空") String adjustType,
            String subjectCode,
            String fromSubjectCode,
            String toSubjectCode,
            BigDecimal amount,
            BigDecimal delta,
            @NotBlank(message = "调整原因不能为空") String reason,
            String evidenceDoc) {
    }

    public record ApproveAdjustmentRequest(String remark) {
    }

    public record RejectAdjustmentRequest(
            @NotBlank(message = "驳回原因不能为空") String remark) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdjustmentRecordDto(
            Long adjustId,
            String projectId,
            String projectName,
            String subjectCode,
            String subjectName,
            String adjustType,
            BigDecimal beforeAmount,
            BigDecimal afterAmount,
            BigDecimal delta,
            String reason,
            String evidenceDoc,
            String pairGroup,
            String status,
            String operator,
            LocalDateTime operatedAt,
            String approver,
            LocalDateTime approvedAt,
            String approvalRemark) {
    }

    public record AdjustmentGroupDto(
            String pairGroup,
            String projectId,
            String projectName,
            String requestType,
            String status,
            BigDecimal totalDelta,
            List<AdjustmentRecordDto> records) {
    }

    public record AdjustmentBaselineDto(
            String projectId,
            String projectName,
            Integer version,
            String versionLabel,
            BigDecimal capRatio,
            List<Item> items) {

        public record Item(
                String subjectCode,
                String subjectName,
                BigDecimal baselineCompany,
                BigDecimal adjustmentTotal,
                BigDecimal adjustedBudget,
                BigDecimal transferCap) {
        }
    }
}
