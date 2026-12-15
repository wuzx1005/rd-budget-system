package com.rdbudget.controller;

import com.rdbudget.dto.ReportDtos.ReportResponse;
import com.rdbudget.service.ReportService;
import com.rdbudget.service.ReportService.ExcelExport;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/budget-execution")
    @PreAuthorize("isAuthenticated()")
    public ReportResponse budgetExecution(@RequestParam(required = false) String projectId,
                                          @RequestParam(required = false) String subjectCode,
                                          @RequestParam(required = false) String phase,
                                          @RequestParam(required = false) String month) {
        return reportService.budgetExecution(projectId, subjectCode, phase, month);
    }

    @GetMapping("/budget-execution/export")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String projectId,
                                         @RequestParam(required = false) String subjectCode,
                                         @RequestParam(required = false) String phase,
                                         @RequestParam(required = false) String month) {
        ExcelExport export = reportService.exportExcel(projectId, subjectCode, phase, month);
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + export.filename() + "\"")
                .body(export.content());
    }
}
