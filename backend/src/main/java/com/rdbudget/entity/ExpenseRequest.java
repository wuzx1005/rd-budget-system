package com.rdbudget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "expense_request")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "request_id")
    private Long requestId;

    @Column(name = "project_id", nullable = false)
    private String projectId;

    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private String applicant;

    @Column(nullable = false)
    private String dept;

    @Column(nullable = false)
    private String status;

    @Column(name = "insufficient_flag", nullable = false)
    private Boolean insufficientFlag;

    @Column(length = 500)
    private String remark;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    private String approver;

    @Column(name = "paid_by")
    private String paidBy;

    @Column(name = "approval_remark", length = 500)
    private String approvalRemark;
}
