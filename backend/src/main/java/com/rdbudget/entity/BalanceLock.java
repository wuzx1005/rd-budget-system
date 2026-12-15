package com.rdbudget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Entity
@Table(name = "balance_lock")
@IdClass(BalanceLock.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class BalanceLock {

    @Id
    @Column(name = "project_id")
    private String projectId;

    @Id
    @Column(name = "subject_code")
    private String subjectCode;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private String projectId;
        private String subjectCode;
    }
}
