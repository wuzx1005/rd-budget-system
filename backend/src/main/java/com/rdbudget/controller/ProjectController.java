package com.rdbudget.controller;

import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ProjectDtos.ProjectCalendarDto;
import com.rdbudget.dto.ProjectDtos.ProjectDto;
import com.rdbudget.dto.ProjectDtos.ProjectRequest;
import com.rdbudget.service.ProjectService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    public PageResult<ProjectDto> list(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        return projectService.list(keyword, status, page, size);
    }

    @GetMapping("/{projectId}")
    public ProjectDto get(@PathVariable String projectId) {
        return projectService.get(projectId);
    }

    @GetMapping("/{projectId}/phase-months")
    public ProjectCalendarDto phaseMonths(@PathVariable String projectId) {
        return projectService.getPhaseMonths(projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public ProjectDto create(@Valid @RequestBody ProjectRequest request) {
        return projectService.create(request);
    }

    @PutMapping("/{projectId}")
    @PreAuthorize("hasAnyRole('ADMIN','PMO')")
    public ProjectDto update(@PathVariable String projectId, @Valid @RequestBody ProjectRequest request) {
        return projectService.update(projectId, request);
    }

    @DeleteMapping("/{projectId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable String projectId) {
        projectService.delete(projectId);
        return ResponseEntity.noContent().build();
    }
}
