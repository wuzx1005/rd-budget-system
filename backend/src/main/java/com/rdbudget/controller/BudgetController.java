package com.rdbudget.controller;

import com.rdbudget.common.PageResult;
import com.rdbudget.dto.BudgetDtos.ApproveRequest;
import com.rdbudget.dto.BudgetDtos.ProjectVersionsDto;
import com.rdbudget.dto.BudgetDtos.ReturnRequest;
import com.rdbudget.dto.BudgetDtos.SaveLinesRequest;
import com.rdbudget.dto.BudgetDtos.VersionDto;
import com.rdbudget.service.BudgetVersionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api")
public class BudgetController {

    private final BudgetVersionService budgetVersionService;

    public BudgetController(BudgetVersionService budgetVersionService) {
        this.budgetVersionService = budgetVersionService;
    }

    @GetMapping("/projects/{projectId}/budget-versions")
    public ProjectVersionsDto listVersions(@PathVariable String projectId) {
        return budgetVersionService.listVersions(projectId);
    }

    @PostMapping("/projects/{projectId}/budget-versions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','PM')")
    public VersionDto createVersion(@PathVariable String projectId) {
        return budgetVersionService.createVersion(projectId);
    }

    @GetMapping("/budget-versions")
    public PageResult<VersionDto> listForReview(@RequestParam(required = false) String status,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size) {
        return budgetVersionService.listForReview(status, page, size);
    }

    @GetMapping("/budget-versions/{id}")
    public VersionDto getVersion(@PathVariable Long id) {
        return budgetVersionService.getVersion(id);
    }

    @PutMapping("/budget-versions/{id}/lines")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','PM')")
    public VersionDto saveLines(@PathVariable Long id, @Valid @RequestBody SaveLinesRequest request) {
        return budgetVersionService.saveLines(id, request);
    }

    @PostMapping("/budget-versions/{id}/submit")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','PM')")
    public VersionDto submit(@PathVariable Long id) {
        return budgetVersionService.submit(id);
    }

    @PostMapping("/budget-versions/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public VersionDto approve(@PathVariable Long id,
                              @RequestBody(required = false) ApproveRequest request) {
        return budgetVersionService.approve(id, request);
    }

    @PostMapping("/budget-versions/{id}/return")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public VersionDto returnToDraft(@PathVariable Long id, @Valid @RequestBody ReturnRequest request) {
        return budgetVersionService.returnToDraft(id, request);
    }
}
