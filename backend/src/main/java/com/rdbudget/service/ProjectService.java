package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.common.PageResult;
import com.rdbudget.common.PhaseCalendar;
import com.rdbudget.dto.ProjectDtos.ProjectCalendarDto;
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

    public ProjectCalendarDto getPhaseMonths(String projectId) {
        Project project = load(projectId);
        return new ProjectCalendarDto(project.getProjectId(), project.getCharterDate(), project.getTr4Date(),
                project.getT0Date(), project.getTr5Date(), project.getEwpDate(),
                PhaseCalendar.split(project.getCharterDate(), project.getTr4Date(),
                        project.getT0Date(), project.getTr5Date(), project.getEwpDate()));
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
        validate(request);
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
        validate(request);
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

    private void validate(ProjectRequest request) {
        validateStatus(request.status());
        String level = trimToNull(request.projectLevel());
        if (level != null && !DomainConstants.PROJECT_LEVELS.contains(level)) {
            throw BusinessException.badRequest("VALIDATION_ERROR",
                    "项目等级不合法，仅支持 新平台/高难度定制/中等难度定制/低难度定制/纯衍生");
        }
        String grade = trimToNull(request.customerGrade());
        if (grade != null && !DomainConstants.CUSTOMER_GRADES.contains(grade)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "客户等级不合法，仅支持 S/A/B/C/D");
        }
        String node = trimToNull(request.currentNode());
        if (node != null && !isAllowedNode(node, request.status())) {
            throw BusinessException.badRequest("VALIDATION_ERROR",
                    "当前节点不合法，仅支持 Charter/TR3/TR4/TR4a/TR5/TR6/EWP");
        }
    }

    private void validateStatus(String status) {
        if (!DomainConstants.PROJECT_STATUS_ORDER.contains(status)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "项目状态不合法");
        }
    }

    private boolean isAllowedNode(String node, String status) {
        if (DomainConstants.CURRENT_NODES.contains(node)) {
            return true;
        }
        return DomainConstants.CURRENT_NODE_UNINITIATED.equals(node)
                && DomainConstants.CURRENT_NODE_UNINITIATED.equals(status);
    }

    private void applyFields(Project project, ProjectRequest request) {
        project.setProjectName(request.projectName().trim());
        project.setPlatform(trimToNull(request.platform()));
        project.setProjectLevel(trimToNull(request.projectLevel()));
        project.setCustomer(trimToNull(request.customer()));
        project.setCustomerGrade(trimToNull(request.customerGrade()));
        project.setCharterDate(request.charterDate());
        project.setTr4Date(request.tr4Date());
        project.setT0Date(request.t0Date());
        project.setTr5Date(request.tr5Date());
        project.setCurrentNode(trimToNull(request.currentNode()));
        project.setEwpDate(request.ewpDate());
        project.setStatus(request.status());
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private ProjectDto toDto(Project project) {
        return new ProjectDto(project.getProjectId(), project.getProjectName(), project.getPlatform(),
                project.getProjectLevel(), project.getCustomer(), project.getCustomerGrade(),
                project.getCharterDate(), project.getTr4Date(), project.getT0Date(), project.getTr5Date(),
                project.getEwpDate(), project.getCurrentNode(),
                project.getStatus(), project.getCreatedAt(), project.getUpdatedAt());
    }
}
