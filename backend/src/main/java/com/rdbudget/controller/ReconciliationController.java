package com.rdbudget.controller;

import com.rdbudget.dto.ReconciliationDtos.ReconciliationDto;
import com.rdbudget.service.ReconciliationService;
import com.rdbudget.service.ReconciliationService.CsvExport;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @GetMapping("/projects/{projectId}/reconciliation")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','FIN_LEAD','AUDITOR')")
    public ReconciliationDto reconciliation(@PathVariable String projectId) {
        return reconciliationService.reconciliation(projectId);
    }

    @GetMapping("/projects/{projectId}/reconciliation/export")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE','FIN_LEAD','AUDITOR')")
    public ResponseEntity<byte[]> export(@PathVariable String projectId) {
        CsvExport export = reconciliationService.exportCsv(projectId);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(export.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(export.content());
    }
}
