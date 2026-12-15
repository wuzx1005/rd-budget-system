package com.rdbudget.controller;

import com.rdbudget.common.PageResult;
import com.rdbudget.dto.ExpenseDtos.ExpenseDetailDto;
import com.rdbudget.dto.ExpenseDtos.ExpenseRemarkRequest;
import com.rdbudget.dto.ExpenseDtos.ExpenseRequestDto;
import com.rdbudget.dto.ExpenseDtos.ExpenseRequestPayload;
import com.rdbudget.service.ExpenseRequestService;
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
@RequestMapping("/api/expense-requests")
public class ExpenseRequestController {

    private final ExpenseRequestService expenseRequestService;

    public ExpenseRequestController(ExpenseRequestService expenseRequestService) {
        this.expenseRequestService = expenseRequestService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT','FIN_LEAD','AUDITOR')")
    public PageResult<ExpenseRequestDto> search(
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) String subjectCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String applicant,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return expenseRequestService.search(projectId, subjectCode, status, applicant, from, to, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT')")
    public ExpenseRequestDto create(@Valid @RequestBody ExpenseRequestPayload payload) {
        return expenseRequestService.create(payload);
    }

    @GetMapping("/{requestId}")
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT','FIN_LEAD','AUDITOR')")
    public ExpenseDetailDto detail(@PathVariable Long requestId) {
        return expenseRequestService.detail(requestId);
    }

    @PutMapping("/{requestId}")
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT')")
    public ExpenseDetailDto update(@PathVariable Long requestId,
                                   @Valid @RequestBody ExpenseRequestPayload payload) {
        return expenseRequestService.update(requestId, payload);
    }

    @PostMapping("/{requestId}/submit")
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT')")
    public ExpenseDetailDto submit(@PathVariable Long requestId) {
        return expenseRequestService.submit(requestId);
    }

    @PostMapping("/{requestId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public ExpenseDetailDto approve(@PathVariable Long requestId,
                                    @RequestBody(required = false) ExpenseRemarkRequest payload) {
        return expenseRequestService.approve(requestId, payload);
    }

    @PostMapping("/{requestId}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public ExpenseDetailDto reject(@PathVariable Long requestId,
                                   @RequestBody(required = false) @Valid ExpenseRemarkRequest payload) {
        return expenseRequestService.reject(requestId, payload);
    }

    @PostMapping("/{requestId}/void")
    @PreAuthorize("hasAnyRole('ADMIN','APPLICANT')")
    public ExpenseDetailDto voidRequest(@PathVariable Long requestId,
                                        @RequestBody(required = false) @Valid ExpenseRemarkRequest payload) {
        return expenseRequestService.voidRequest(requestId, payload);
    }

    @PostMapping("/{requestId}/pay")
    @PreAuthorize("hasAnyRole('ADMIN','FIN_LEAD')")
    public ExpenseDetailDto pay(@PathVariable Long requestId,
                                @RequestBody(required = false) @Valid ExpenseRemarkRequest payload) {
        return expenseRequestService.pay(requestId, payload);
    }
}
