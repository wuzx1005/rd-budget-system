package com.rdbudget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project")
@Getter
@Setter
@NoArgsConstructor
public class Project {

    @Id
    @Column(name = "project_id")
    private String projectId;

    @Column(name = "project_name", nullable = false)
    private String projectName;

    private String platform;

    @Column(name = "project_level")
    private String projectLevel;

    private String customer;

    @Column(name = "customer_grade")
    private String customerGrade;

    @Column(name = "charter_date")
    private LocalDate charterDate;

    @Column(name = "tr4_date")
    private LocalDate tr4Date;

    @Column(name = "t0_date")
    private LocalDate t0Date;

    @Column(name = "tr5_date")
    private LocalDate tr5Date;

    @Column(name = "current_node")
    private String currentNode;

    @Column(name = "ewp_date")
    private LocalDate ewpDate;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
