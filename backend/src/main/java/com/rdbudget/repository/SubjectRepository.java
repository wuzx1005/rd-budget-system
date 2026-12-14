package com.rdbudget.repository;

import com.rdbudget.entity.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubjectRepository extends JpaRepository<Subject, String> {

    List<Subject> findAllByOrderBySubjectCodeAsc();

    List<Subject> findByEnabledOrderBySubjectCodeAsc(Boolean enabled);
}
