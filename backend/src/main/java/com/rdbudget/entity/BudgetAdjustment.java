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
@Table(name = "budget_adjustment")
@Getter
@Setter
@NoArgsConstructor
public class BudgetAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "adjust_id")
    private Long adjustId;

    @Column(name = "project_id", nullable = false)
    private String projectId;

    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @Column(name = "adjust_type", nullable = false)
    private String adjustType;

    @Column(name = "before_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal beforeAmount;

    @Column(name = "after_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal afterAmount;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal delta;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "evidence_doc", length = 255)
    private String evidenceDoc;

    @Column(name = "pair_group", length = 40)
    private String pairGroup;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private String operator;

    @Column(name = "operated_at", nullable = false)
    private LocalDateTime operatedAt;

    private String approver;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "approval_remark", length = 500)
    private String approvalRemark;
}
