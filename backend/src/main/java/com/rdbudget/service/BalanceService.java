package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.BalanceDtos.BalanceDto;
import com.rdbudget.dto.BalanceDtos.ProjectBalancesDto;
import com.rdbudget.dto.BalanceDtos.ProjectBalancesDto.Item;
import com.rdbudget.entity.BudgetVersion;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class BalanceService {

    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final BudgetVersionRepository versionRepository;
    private final BudgetBaselineRepository baselineRepository;

    public BalanceService(ProjectRepository projectRepository, SubjectRepository subjectRepository,
                          BudgetVersionRepository versionRepository,
                          BudgetBaselineRepository baselineRepository) {
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.versionRepository = versionRepository;
        this.baselineRepository = baselineRepository;
    }

    public BalanceDto getBalance(String projectId, String subjectCode) {
        if (!projectRepository.existsById(projectId)) {
            throw BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在");
        }
        if (!subjectRepository.existsById(subjectCode)) {
            throw BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在");
        }
        BudgetVersion effective = effectiveVersion(projectId);
        if (effective == null) {
            return new BalanceDto(projectId, subjectCode, null, null,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal baseline = baselineRepository.sumSubjectAmount(projectId,
                effective.getVersion(), subjectCode);
        return new BalanceDto(projectId, subjectCode, effective.getVersion(),
                DomainConstants.versionLabel(effective.getVersion()), baseline,
                BigDecimal.ZERO, BigDecimal.ZERO, baseline);
    }

    public ProjectBalancesDto projectBalances(String projectId) {
        if (!projectRepository.existsById(projectId)) {
            throw BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在");
        }
        BudgetVersion effective = effectiveVersion(projectId);
        Map<String, BigDecimal> sums = new HashMap<>();
        if (effective != null) {
            for (Object[] row : baselineRepository.sumBySubject(projectId, effective.getVersion())) {
                sums.put((String) row[0], (BigDecimal) row[1]);
            }
        }
        List<Subject> subjects = subjectRepository.findAllByOrderBySubjectCodeAsc();
        List<Item> items = subjects.stream().map(subject -> {
            BigDecimal baseline = sums.getOrDefault(subject.getSubjectCode(), BigDecimal.ZERO);
            return new Item(subject.getSubjectCode(), subject.getSubjectName(), baseline,
                    BigDecimal.ZERO, BigDecimal.ZERO, baseline);
        }).toList();
        return new ProjectBalancesDto(projectId,
                effective == null ? null : effective.getVersion(),
                effective == null ? null : DomainConstants.versionLabel(effective.getVersion()),
                items);
    }

    private BudgetVersion effectiveVersion(String projectId) {
        return versionRepository.findFirstByProjectIdAndStatusInOrderByVersionDesc(projectId,
                        List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN))
                .orElse(null);
    }
}
