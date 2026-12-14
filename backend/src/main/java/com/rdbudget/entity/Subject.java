package com.rdbudget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subject")
@Getter
@Setter
@NoArgsConstructor
public class Subject {

    @Id
    @Column(name = "subject_code")
    private String subjectCode;

    @Column(name = "subject_name", nullable = false)
    private String subjectName;

    @Column(nullable = false)
    private String category;

    @Column(name = "owner_dept")
    private String ownerDept;

    @Column(name = "budget_controllable", nullable = false)
    private Boolean budgetControllable;

    @Column(nullable = false)
    private Boolean enabled;
}
