package com.rdbudget.dto;

import com.rdbudget.dto.BalanceDtos.BalanceDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class ExpenseDtos {

    private ExpenseDtos() {
    }

    public record ExpenseRequestPayload(
            @NotBlank(message = "项目不能为空") String projectId,
            @NotBlank(message = "科目不能为空") String subjectCode,
            BigDecimal amount,
            @NotBlank(message = "部门不能为空")
            @Size(max = 50, message = "部门不超过 50 字") String dept,
            @Size(max = 500, message = "备注不超过 500 字") String remark) {
    }

    public record ExpenseRemarkRequest(
            @Size(max = 500, message = "审批意见不超过 500 字") String remark) {
    }

    public record ExpenseRequestDto(
            Long requestId,
            String projectId,
            String projectName,
            String subjectCode,
            String subjectName,
            BigDecimal amount,
            String applicant,
            String dept,
            String status,
            boolean insufficientFlag,
            String insufficientLabel,
            String remark,
            LocalDateTime createdAt,
            LocalDateTime approvedAt,
            LocalDateTime paidAt,
            String approver,
            String paidBy,
            String approvalRemark) {
    }

    public record ExpenseDetailDto(
            Long requestId,
            String projectId,
            String projectName,
            String subjectCode,
            String subjectName,
            BigDecimal amount,
            String applicant,
            String dept,
            String status,
            boolean insufficientFlag,
            String insufficientLabel,
            String remark,
            LocalDateTime createdAt,
            LocalDateTime approvedAt,
            LocalDateTime paidAt,
            String approver,
            String paidBy,
            String approvalRemark,
            BalanceDto balance,
            BigDecimal availableExcludingSelf,
            BigDecimal gap,
            boolean hardBlockEnabled) {
    }
}
