package com.rdbudget.service;

import com.rdbudget.common.BusinessException;
import com.rdbudget.common.DomainConstants;
import com.rdbudget.dto.ReportDtos.ReportFilters;
import com.rdbudget.dto.ReportDtos.ReportItem;
import com.rdbudget.dto.ReportDtos.ReportResponse;
import com.rdbudget.dto.ReportDtos.ReportSummary;
import com.rdbudget.entity.Project;
import com.rdbudget.entity.Subject;
import com.rdbudget.repository.BudgetAdjustmentRepository;
import com.rdbudget.repository.BudgetBaselineRepository;
import com.rdbudget.repository.ExpenseRequestRepository;
import com.rdbudget.repository.ProjectRepository;
import com.rdbudget.repository.SubjectRepository;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private SubjectRepository subjectRepository;
    @Mock
    private BudgetBaselineRepository baselineRepository;
    @Mock
    private BudgetAdjustmentRepository adjustmentRepository;
    @Mock
    private ExpenseRequestRepository expenseRequestRepository;
    @Mock
    private AppConfigService appConfigService;

    @InjectMocks
    private ReportService service;

    private List<Object[]> rows(Object[]... items) {
        return new ArrayList<>(List.of(items));
    }

    private Object[] row(String projectId, String subjectCode, String amount) {
        return new Object[]{projectId, subjectCode, new BigDecimal(amount)};
    }

    private void stubNames() {
        lenient().when(projectRepository.findAllById(any())).thenAnswer(inv -> {
            Iterable<String> ids = inv.getArgument(0);
            List<Project> projects = new ArrayList<>();
            for (String id : ids) {
                Project project = new Project();
                project.setProjectId(id);
                project.setProjectName("项目" + id);
                projects.add(project);
            }
            return projects;
        });
        lenient().when(subjectRepository.findAllById(any())).thenAnswer(inv -> {
            Iterable<String> codes = inv.getArgument(0);
            List<Subject> subjects = new ArrayList<>();
            for (String code : codes) {
                Subject subject = new Subject();
                subject.setSubjectCode(code);
                subject.setSubjectName("科目" + code);
                subjects.add(subject);
            }
            return subjects;
        });
    }

    private void stubEmptyAggregates() {
        lenient().when(baselineRepository.sumEffectiveBySubject(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(adjustmentRepository.sumDeltaByProjectAndSubject(any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(), any()))
                .thenReturn(List.of());
    }

    @Test
    void computesMetricsSummaryHighlightAndSortsByProjectAndSubject() {
        stubNames();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));
        when(baselineRepository.sumEffectiveBySubject(any(), any(), any(), any(), any(), any()))
                .thenReturn(rows(row("R27001", "SAMPLE", "100000.00"), row("R27001", "HR", "0.00")));
        when(adjustmentRepository.sumDeltaByProjectAndSubject(any(), any(), any()))
                .thenReturn(rows(row("R27001", "SAMPLE", "20000.00")));
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(DomainConstants.EXPENSE_OCCUPIED_STATUSES)))
                .thenReturn(rows(row("R27001", "SAMPLE", "50000.00")));
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(List.of(DomainConstants.EXPENSE_PAID))))
                .thenReturn(rows(row("R27001", "SAMPLE", "144000.00")));

        ReportResponse response = service.budgetExecution(null, null, null, null);

        assertEquals(new BigDecimal("1.00"), response.threshold());
        assertEquals(2, response.items().size());
        ReportItem hr = response.items().get(0);
        assertEquals("HR", hr.subjectCode());
        assertEquals("科目HR", hr.subjectName());
        assertEquals(0, hr.budgetAmount().compareTo(new BigDecimal("0.00")));
        assertNull(hr.executionRate());
        assertFalse(hr.highlight());

        ReportItem sample = response.items().get(1);
        assertEquals("R27001", sample.projectId());
        assertEquals("项目R27001", sample.projectName());
        assertEquals("SAMPLE", sample.subjectCode());
        assertEquals(0, sample.budgetAmount().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, sample.adjustmentTotal().compareTo(new BigDecimal("20000.00")));
        assertEquals(0, sample.adjustedBudget().compareTo(new BigDecimal("120000.00")));
        assertEquals(0, sample.occupied().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, sample.incurred().compareTo(new BigDecimal("144000.00")));
        assertEquals(0, sample.available().compareTo(new BigDecimal("-74000.00")));
        assertEquals(new BigDecimal("1.2000"), sample.executionRate());
        assertTrue(sample.highlight());

        ReportSummary summary = response.summary();
        assertEquals(0, summary.budgetTotal().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, summary.adjustmentTotal().compareTo(new BigDecimal("20000.00")));
        assertEquals(0, summary.adjustedBudgetTotal().compareTo(new BigDecimal("120000.00")));
        assertEquals(0, summary.occupiedTotal().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, summary.incurredTotal().compareTo(new BigDecimal("144000.00")));
        assertEquals(0, summary.availableTotal().compareTo(new BigDecimal("-74000.00")));
        assertEquals(1, summary.overBudgetSubjectCount());
        assertNull(response.filters().projectId());
        assertNull(response.filters().subjectCode());
        assertNull(response.filters().phase());
        assertNull(response.filters().month());
    }

    @Test
    void usesStrictGreaterThanThreshold() {
        stubNames();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.20"));
        when(baselineRepository.sumEffectiveBySubject(any(), any(), any(), any(), any(), any()))
                .thenReturn(rows(row("R27001", "SAMPLE", "100000.00"),
                        row("R27001", "HR", "100000.00")));
        when(adjustmentRepository.sumDeltaByProjectAndSubject(any(), any(), any())).thenReturn(List.of());
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(DomainConstants.EXPENSE_OCCUPIED_STATUSES))).thenReturn(List.of());
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(List.of(DomainConstants.EXPENSE_PAID))))
                .thenReturn(rows(row("R27001", "SAMPLE", "120000.00"),
                        row("R27001", "HR", "118000.00")));

        ReportResponse response = service.budgetExecution(null, null, null, null);

        ReportItem hr = response.items().get(0);
        ReportItem sample = response.items().get(1);
        assertEquals(new BigDecimal("1.1800"), hr.executionRate());
        assertFalse(hr.highlight());
        assertEquals(new BigDecimal("1.2000"), sample.executionRate());
        assertFalse(sample.highlight());
        assertEquals(0, response.summary().overBudgetSubjectCount());

        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.19"));
        ReportResponse stricter = service.budgetExecution(null, null, null, null);
        assertEquals(1, stricter.summary().overBudgetSubjectCount());
        assertTrue(stricter.items().get(1).highlight());
        assertFalse(stricter.items().get(0).highlight());
    }

    @Test
    void highlightsWhenAdjustedBudgetIsZeroOrNegativeAndIncurredIsPositive() {
        stubNames();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));
        when(baselineRepository.sumEffectiveBySubject(any(), any(), any(), any(), any(), any()))
                .thenReturn(rows(row("R27001", "SAMPLE", "0.00")));
        when(adjustmentRepository.sumDeltaByProjectAndSubject(any(), any(), any()))
                .thenReturn(rows(row("R27001", "CERT", "-50.00")));
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(DomainConstants.EXPENSE_OCCUPIED_STATUSES))).thenReturn(List.of());
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(List.of(DomainConstants.EXPENSE_PAID))))
                .thenReturn(rows(row("R27001", "SAMPLE", "100.00"),
                        row("R27001", "CERT", "10.00")));

        ReportResponse response = service.budgetExecution(null, null, null, null);

        assertEquals(2, response.items().size());
        ReportItem cert = response.items().get(0);
        assertEquals("CERT", cert.subjectCode());
        assertEquals(0, cert.adjustedBudget().compareTo(new BigDecimal("-50.00")));
        assertNull(cert.executionRate());
        assertTrue(cert.highlight());

        ReportItem sample = response.items().get(1);
        assertEquals("SAMPLE", sample.subjectCode());
        assertEquals(0, sample.adjustedBudget().compareTo(new BigDecimal("0.00")));
        assertNull(sample.executionRate());
        assertTrue(sample.highlight());
        assertEquals(2, response.summary().overBudgetSubjectCount());
    }

    @Test
    void includesNonZeroRowsAndSkipsZeroOnlyRows() {
        stubNames();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));
        when(baselineRepository.sumEffectiveBySubject(any(), any(), any(), any(), any(), any()))
                .thenReturn(rows(row("R27001", "SAMPLE", "100000.00")));
        when(adjustmentRepository.sumDeltaByProjectAndSubject(any(), any(), any()))
                .thenReturn(rows(row("R27002", "CERT", "500.00"), row("R27001", "ZERO", "0.00")));
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(DomainConstants.EXPENSE_OCCUPIED_STATUSES)))
                .thenReturn(rows(row("R27001", "SAMPLE", "0.00")));
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses(any(), any(),
                eq(List.of(DomainConstants.EXPENSE_PAID))))
                .thenReturn(rows(row("R27002", "TRAVEL", "800.00")));

        ReportResponse response = service.budgetExecution(null, null, null, null);

        assertEquals(List.of("R27001|SAMPLE", "R27002|CERT", "R27002|TRAVEL"),
                response.items().stream()
                        .map(item -> item.projectId() + "|" + item.subjectCode()).toList());
    }

    @Test
    void returnsEmptyItemsAndZeroSummaryWhenNoRows() {
        stubEmptyAggregates();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));

        ReportResponse response = service.budgetExecution(null, null, null, null);

        assertTrue(response.items().isEmpty());
        ReportSummary summary = response.summary();
        assertEquals(0, summary.budgetTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.adjustmentTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.adjustedBudgetTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.occupiedTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.incurredTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.availableTotal().compareTo(new BigDecimal("0.00")));
        assertEquals(0, summary.overBudgetSubjectCount());
    }

    @Test
    void appliesCombinableFiltersToBaselineOnlyAndTrimsInputs() {
        stubNames();
        when(projectRepository.existsById("R27001")).thenReturn(true);
        when(subjectRepository.existsById("SAMPLE")).thenReturn(true);
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));
        when(baselineRepository.sumEffectiveBySubject(eq("公司承担"),
                eq(List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN)),
                eq("R27001"), eq("SAMPLE"), eq("T0-TR5"), eq("2026-03")))
                .thenReturn(rows(row("R27001", "SAMPLE", "30000.00")));
        when(adjustmentRepository.sumDeltaByProjectAndSubject("R27001", "SAMPLE",
                DomainConstants.ADJUST_APPROVED)).thenReturn(List.of());
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses("R27001", "SAMPLE",
                DomainConstants.EXPENSE_OCCUPIED_STATUSES)).thenReturn(List.of());
        when(expenseRequestRepository.sumByProjectAndSubjectAndStatuses("R27001", "SAMPLE",
                List.of(DomainConstants.EXPENSE_PAID))).thenReturn(List.of());

        ReportResponse response = service.budgetExecution(" R27001 ", " SAMPLE ", " T0-TR5 ", " 2026-03 ");

        assertEquals(new ReportFilters("R27001", "SAMPLE", "T0-TR5", "2026-03"), response.filters());
        assertEquals(1, response.items().size());
        verify(baselineRepository).sumEffectiveBySubject(eq("公司承担"),
                eq(List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN)),
                eq("R27001"), eq("SAMPLE"), eq("T0-TR5"), eq("2026-03"));
        verify(adjustmentRepository).sumDeltaByProjectAndSubject("R27001", "SAMPLE",
                DomainConstants.ADJUST_APPROVED);
    }

    @Test
    void rejectsInvalidPhaseAndMonthWith400() {
        BusinessException phase = assertThrows(BusinessException.class,
                () -> service.budgetExecution(null, null, "BAD", null));
        assertEquals("VALIDATION_ERROR", phase.getCode());
        assertEquals(HttpStatus.BAD_REQUEST, phase.getStatus());
        assertEquals("阶段不合法，仅支持 KO-TR4/TR4-T0/T0-TR5/TR5-维护", phase.getMessage());

        BusinessException month = assertThrows(BusinessException.class,
                () -> service.budgetExecution(null, null, null, "2026-13"));
        assertEquals("VALIDATION_ERROR", month.getCode());
        assertEquals("月份格式应为 yyyy-MM", month.getMessage());
    }

    @Test
    void rejectsMissingProjectAndSubjectWith404() {
        when(projectRepository.existsById("R99999")).thenReturn(false);
        BusinessException project = assertThrows(BusinessException.class,
                () -> service.budgetExecution("R99999", null, null, null));
        assertEquals("PROJECT_NOT_FOUND", project.getCode());
        assertEquals(HttpStatus.NOT_FOUND, project.getStatus());
        assertEquals("项目不存在", project.getMessage());

        when(subjectRepository.existsById("NOPE")).thenReturn(false);
        BusinessException subject = assertThrows(BusinessException.class,
                () -> service.budgetExecution(null, "NOPE", null, null));
        assertEquals("SUBJECT_NOT_FOUND", subject.getCode());
        assertEquals(HttpStatus.NOT_FOUND, subject.getStatus());
        assertEquals("科目不存在", subject.getMessage());
    }

    @Test
    void exportExcelUsesTimestampedFilenameAndEmptyWorkbook() {
        stubNames();
        stubEmptyAggregates();
        when(appConfigService.executionRateThreshold()).thenReturn(new BigDecimal("1.00"));

        ReportService.ExcelExport export = service.exportExcel(null, null, null, null);

        assertTrue(export.filename().matches("budget-execution-report-\\d{8}-\\d{6}\\.xlsx"),
                export.filename());
        assertTrue(export.content().length > 0);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(export.content()))) {
            assertNotNull(workbook.getSheet("预算执行报表"));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    void buildExcelWritesHeadersFormatsHighlightAndSummaryRows() throws Exception {
        List<ReportItem> items = List.of(
                new ReportItem("R27001", "项目一", "SAMPLE", "样机费",
                        new BigDecimal("100000.00"), new BigDecimal("20000.00"),
                        new BigDecimal("120000.00"), new BigDecimal("50000.00"),
                        new BigDecimal("144000.00"), new BigDecimal("-74000.00"),
                        new BigDecimal("1.2000"), true),
                new ReportItem("R27001", "项目一", "HR", "人工费",
                        new BigDecimal("0.00"), new BigDecimal("0.00"),
                        new BigDecimal("0.00"), new BigDecimal("0.00"),
                        new BigDecimal("0.00"), new BigDecimal("0.00"), null, false));
        ReportSummary summary = new ReportSummary(new BigDecimal("100000.00"),
                new BigDecimal("20000.00"), new BigDecimal("120000.00"),
                new BigDecimal("50000.00"), new BigDecimal("144000.00"),
                new BigDecimal("-74000.00"), 1);
        ReportResponse report = new ReportResponse(
                new ReportFilters("R27001", null, "KO-TR4", "2026-03"),
                new BigDecimal("1.00"), summary, items);

        byte[] bytes = service.buildExcel(report);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheet("预算执行报表");
            assertNotNull(sheet);
            assertEquals("研发项目预算执行报表", sheet.getRow(0).getCell(0).getStringCellValue());
            String info = sheet.getRow(1).getCell(0).getStringCellValue();
            assertTrue(info.contains("项目=R27001"));
            assertTrue(info.contains("科目=全部"));
            assertTrue(info.contains("阶段=KO-TR4"));
            assertTrue(info.contains("月份=2026-03"));
            assertTrue(info.contains("执行率阈值=1.00"));

            Row header = sheet.getRow(2);
            String[] expectedHeaders = {"项目编号", "项目名称", "科目编码", "科目名称",
                    "预算额", "调整累计", "调整后预算", "占用", "已发生", "可用余额", "执行率", "超支标记"};
            assertEquals(expectedHeaders.length, header.getLastCellNum());
            for (int i = 0; i < expectedHeaders.length; i++) {
                assertEquals(expectedHeaders[i], header.getCell(i).getStringCellValue());
            }

            Row highlighted = sheet.getRow(3);
            assertEquals("R27001", highlighted.getCell(0).getStringCellValue());
            assertEquals("SAMPLE", highlighted.getCell(2).getStringCellValue());
            assertEquals(100000.0, highlighted.getCell(4).getNumericCellValue(), 0.001);
            assertEquals(20000.0, highlighted.getCell(5).getNumericCellValue(), 0.001);
            assertEquals(120000.0, highlighted.getCell(6).getNumericCellValue(), 0.001);
            assertEquals(50000.0, highlighted.getCell(7).getNumericCellValue(), 0.001);
            assertEquals(144000.0, highlighted.getCell(8).getNumericCellValue(), 0.001);
            assertEquals(-74000.0, highlighted.getCell(9).getNumericCellValue(), 0.001);
            assertEquals(1.2d, highlighted.getCell(10).getNumericCellValue(), 0.0001);
            assertEquals("是", highlighted.getCell(11).getStringCellValue());

            CellStyle amountStyle = highlighted.getCell(4).getCellStyle();
            CellStyle ratioStyle = highlighted.getCell(10).getCellStyle();
            assertEquals("#,##0.00", amountStyle.getDataFormatString());
            assertEquals("0.00%", ratioStyle.getDataFormatString());
            XSSFCellStyle highlightStyle = (XSSFCellStyle) amountStyle;
            assertEquals(FillPatternType.SOLID_FOREGROUND, highlightStyle.getFillPattern());
            assertArrayEquals(new byte[]{(byte) 0xE6, (byte) 0xA2, (byte) 0x3C},
                    highlightStyle.getFillForegroundColorColor().getRGB());

            Row normal = sheet.getRow(4);
            assertEquals("—", normal.getCell(10).getStringCellValue());
            assertEquals("否", normal.getCell(11).getStringCellValue());
            assertEquals("#,##0.00", normal.getCell(4).getCellStyle().getDataFormatString());

            int totalRowIndex = -1;
            int overRowIndex = -1;
            int thresholdRowIndex = -1;
            for (int i = 5; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || row.getCell(0) == null) {
                    continue;
                }
                String label = row.getCell(0).getStringCellValue();
                if ("合计".equals(label)) {
                    totalRowIndex = i;
                } else if ("超支科目数".equals(label)) {
                    overRowIndex = i;
                } else if ("执行率阈值".equals(label)) {
                    thresholdRowIndex = i;
                }
            }
            assertTrue(totalRowIndex > 0);
            assertTrue(overRowIndex > 0);
            assertTrue(thresholdRowIndex > 0);

            Row totalRow = sheet.getRow(totalRowIndex);
            assertEquals("合计", totalRow.getCell(0).getStringCellValue());
            assertEquals(100000.0, totalRow.getCell(4).getNumericCellValue(), 0.001);
            assertEquals(20000.0, totalRow.getCell(5).getNumericCellValue(), 0.001);
            assertEquals(120000.0, totalRow.getCell(6).getNumericCellValue(), 0.001);
            assertEquals(50000.0, totalRow.getCell(7).getNumericCellValue(), 0.001);
            assertEquals(144000.0, totalRow.getCell(8).getNumericCellValue(), 0.001);
            assertEquals(-74000.0, totalRow.getCell(9).getNumericCellValue(), 0.001);

            Row overRow = sheet.getRow(overRowIndex);
            assertEquals(1.0d, overRow.getCell(11).getNumericCellValue(), 0.001);
            Row thresholdRow = sheet.getRow(thresholdRowIndex);
            assertEquals(1.0d, thresholdRow.getCell(10).getNumericCellValue(), 0.001);
        }
    }
}
