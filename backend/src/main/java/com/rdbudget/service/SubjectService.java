package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.dto.SubjectDtos.SubjectDto;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.SubjectRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SubjectService {

    private final SubjectRepository subjectRepository;

    public SubjectService(SubjectRepository subjectRepository) {
        this.subjectRepository = subjectRepository;
    }

    public List<SubjectDto> list(Boolean enabled) {
        List<Subject> subjects = enabled == null
                ? subjectRepository.findAllByOrderBySubjectCodeAsc()
                : subjectRepository.findByEnabledOrderBySubjectCodeAsc(enabled);
        return subjects.stream().map(this::toDto).toList();
    }

    @Transactional
    public SubjectDto setEnabled(String subjectCode, boolean enabled) {
        Subject subject = subjectRepository.findById(subjectCode)
                .orElseThrow(() -> BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在"));
        subject.setEnabled(enabled);
        subjectRepository.save(subject);
        return toDto(subject);
    }

    private SubjectDto toDto(Subject subject) {
        return new SubjectDto(subject.getSubjectCode(), subject.getSubjectName(), subject.getCategory(),
                subject.getOwnerDept(), subject.getBudgetControllable(), subject.getEnabled());
    }
}
