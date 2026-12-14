package com.rdbudget.controller;

import com.rdbudget.dto.SubjectDtos.EnabledRequest;
import com.rdbudget.dto.SubjectDtos.SubjectDto;
import com.rdbudget.service.SubjectService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/subjects")
public class SubjectController {

    private final SubjectService subjectService;

    public SubjectController(SubjectService subjectService) {
        this.subjectService = subjectService;
    }

    @GetMapping
    public List<SubjectDto> list(@RequestParam(required = false) Boolean enabled) {
        return subjectService.list(enabled);
    }

    @PatchMapping("/{subjectCode}/enabled")
    @PreAuthorize("hasRole('ADMIN')")
    public SubjectDto setEnabled(@PathVariable String subjectCode,
                                 @Valid @RequestBody EnabledRequest request) {
        return subjectService.setEnabled(subjectCode, request.enabled());
    }
}
