package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.ProjectDtos.ProjectRequest;
import com.rdbudget.entity.Project;
import com.rdbudget.repository.BudgetVersionRepository;
import com.rdbudget.repository.ProjectRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final BudgetVersionRepository budgetVersionRepository;

    public ProjectService(ProjectRepository projectRepository, BudgetVersionRepository budgetVersionRepository) {
        this.projectRepository = projectRepository;
        this.budgetVersionRepository = budgetVersionRepository;
    }

    public PageResult<ProjectDto> list(String keyword, String status, int page, int size) {
        int pageNumber = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        Specification<Project> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (StringUtils.hasText(keyword)) {
                String pattern = "%" + keyword.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("projectId")), pattern),
                        cb.like(cb.lower(root.get("projectName")), pattern)));
            }
            if (StringUtils.hasText(status)) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Project> result = projectRepository.findAll(specification,
                PageRequest.of(pageNumber - 1, pageSize, Sort.by(Sort.Direction.ASC, "projectId")));
        return new PageResult<>(result.getContent().stream().map(this::toDto).toList(),
                result.getTotalElements(), pageNumber, pageSize);
    }

    public ProjectDto get(String projectId) {
        return toDto(load(projectId));
    }

    @Transactional
    public ProjectDto create(ProjectRequest request) {
        if (!StringUtils.hasText(request.projectId())) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "项目编号不能为空");
        }
        String projectId = request.projectId().trim();
        if (projectRepository.existsById(projectId)) {
            throw BusinessException.conflict("PROJECT_EXISTS", "项目编号已存在");
        }
        validateStatus(request.status());
        Project project = new Project();
        project.setProjectId(projectId);
        applyFields(project, request);
        LocalDateTime now = LocalDateTime.now();
        project.setCreatedAt(now);
        project.setUpdatedAt(now);
        projectRepository.save(project);
        return toDto(project);
    }

    @Transactional
    public ProjectDto update(String projectId, ProjectRequest request) {
        Project project = load(projectId);
        validateStatus(request.status());
        applyFields(project, request);
        project.setUpdatedAt(LocalDateTime.now());
        projectRepository.save(project);
        return toDto(project);
    }

    @Transactional
    public void delete(String projectId) {
        Project project = load(projectId);
        if (budgetVersionRepository.existsByProjectId(projectId)) {
            throw BusinessException.conflict("PROJECT_HAS_BUDGET", "项目存在预算数据，不能删除");
        }
        projectRepository.delete(project);
    }

    private Project load(String projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在"));
    }

    private void validateStatus(String status) {
        if (!DomainConstants.PROJECT_STATUS_ORDER.contains(status)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "项目状态不合法");
        }
    }

    private void applyFields(Project project, ProjectRequest request) {
        project.setProjectName(request.projectName().trim());
        project.setPlatform(request.platform());
        project.setProjectLevel(request.projectLevel());
        project.setCustomer(request.customer());
        project.setCustomerGrade(request.customerGrade());
        project.setCharterDate(request.charterDate());
        project.setCurrentNode(request.currentNode());
        project.setEwpDate(request.ewpDate());
        project.setStatus(request.status());
    }

    private ProjectDto toDto(Project project) {
        return new ProjectDto(project.getProjectId(), project.getProjectName(), project.getPlatform(),
                project.getProjectLevel(), project.getCustomer(), project.getCustomerGrade(),
                project.getCharterDate(), project.getCurrentNode(), project.getEwpDate(),
                project.getStatus(), project.getCreatedAt(), project.getUpdatedAt());
    }
}
