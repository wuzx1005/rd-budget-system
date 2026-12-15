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
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class ReportService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final List<String> EFFECTIVE_STATUSES =
            List.of(DomainConstants.BUDGET_APPROVED, DomainConstants.BUDGET_FROZEN);
    private static final List<String> PAID_STATUSES = List.of(DomainConstants.EXPENSE_PAID);
    private static final String MONTH_PATTERN = "\\d{4}-(0[1-9]|1[0-2])";
    private static final String SHEET_NAME = "预算执行报表";
    private static final String TITLE = "研发项目预算执行报表";
    private static final String[] EXCEL_HEADERS = {
            "项目编号", "项目名称", "科目编码", "科目名称",
            "预算额", "调整累计", "调整后预算", "占用", "已发生", "可用余额", "执行率", "超支标记"
    };
    private static final int[] COLUMN_WIDTHS = {12, 28, 14, 14, 15, 15, 16, 15, 15, 15, 12, 10};

    private final ProjectRepository projectRepository;
    private final SubjectRepository subjectRepository;
    private final BudgetBaselineRepository baselineRepository;
    private final BudgetAdjustmentRepository adjustmentRepository;
    private final ExpenseRequestRepository expenseRequestRepository;
    private final AppConfigService appConfigService;

    public ReportService(ProjectRepository projectRepository,
                         SubjectRepository subjectRepository,
                         BudgetBaselineRepository baselineRepository,
                         BudgetAdjustmentRepository adjustmentRepository,
                         ExpenseRequestRepository expenseRequestRepository,
                         AppConfigService appConfigService) {
        this.projectRepository = projectRepository;
        this.subjectRepository = subjectRepository;
        this.baselineRepository = baselineRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.expenseRequestRepository = expenseRequestRepository;
        this.appConfigService = appConfigService;
    }

    public ReportResponse budgetExecution(String projectId, String subjectCode, String phase, String month) {
        String projectFilter = trimToNull(projectId);
        String subjectFilter = trimToNull(subjectCode);
        String phaseFilter = trimToNull(phase);
        String monthFilter = trimToNull(month);

        if (projectFilter != null && !projectRepository.existsById(projectFilter)) {
            throw BusinessException.notFound("PROJECT_NOT_FOUND", "项目不存在");
        }
        if (subjectFilter != null && !subjectRepository.existsById(subjectFilter)) {
            throw BusinessException.notFound("SUBJECT_NOT_FOUND", "科目不存在");
        }
        if (phaseFilter != null && !DomainConstants.PHASES.contains(phaseFilter)) {
            throw BusinessException.badRequest("VALIDATION_ERROR",
                    "阶段不合法，仅支持 KO-TR4/TR4-T0/T0-TR5/TR5-维护");
        }
        if (monthFilter != null && !monthFilter.matches(MONTH_PATTERN)) {
            throw BusinessException.badRequest("VALIDATION_ERROR", "月份格式应为 yyyy-MM");
        }

        BigDecimal threshold = appConfigService.executionRateThreshold();

        Map<RowKey, BigDecimal> baseline = toKeyMap(baselineRepository.sumEffectiveBySubject(
                DomainConstants.BEAR_PARTY_COMPANY, EFFECTIVE_STATUSES,
                projectFilter, subjectFilter, phaseFilter, monthFilter));
        Map<RowKey, BigDecimal> adjustments = toKeyMap(adjustmentRepository.sumDeltaByProjectAndSubject(
                projectFilter, subjectFilter, DomainConstants.ADJUST_APPROVED));
        Map<RowKey, BigDecimal> occupiedMap = toKeyMap(expenseRequestRepository
                .sumByProjectAndSubjectAndStatuses(projectFilter, subjectFilter,
                        DomainConstants.EXPENSE_OCCUPIED_STATUSES));
        Map<RowKey, BigDecimal> incurredMap = toKeyMap(expenseRequestRepository
                .sumByProjectAndSubjectAndStatuses(projectFilter, subjectFilter, PAID_STATUSES));

        Set<RowKey> keys = new TreeSet<>(Comparator.comparing(RowKey::projectId)
                .thenComparing(RowKey::subjectCode));
        keys.addAll(baseline.keySet());
        addNonZeroKeys(keys, adjustments);
        addNonZeroKeys(keys, occupiedMap);
        addNonZeroKeys(keys, incurredMap);

        List<String> projectIds = keys.stream().map(RowKey::projectId).distinct().toList();
        List<String> subjectCodes = keys.stream().map(RowKey::subjectCode).distinct().toList();
        Map<String, String> projectNames = projectRepository.findAllById(projectIds).stream()
                .collect(HashMap::new, (map, project) -> map.put(project.getProjectId(), project.getProjectName()),
                        HashMap::putAll);
        Map<String, String> subjectNames = subjectRepository.findAllById(subjectCodes).stream()
                .collect(HashMap::new, (map, subject) -> map.put(subject.getSubjectCode(), subject.getSubjectName()),
                        HashMap::putAll);

        BigDecimal budgetTotal = ZERO;
        BigDecimal adjustmentTotalSum = ZERO;
        BigDecimal adjustedBudgetTotal = ZERO;
        BigDecimal occupiedTotal = ZERO;
        BigDecimal incurredTotal = ZERO;
        BigDecimal availableTotal = ZERO;
        int overBudgetCount = 0;
        List<ReportItem> items = new java.util.ArrayList<>(keys.size());

        for (RowKey key : keys) {
            BigDecimal budgetAmount = scale2(baseline.get(key));
            BigDecimal adjustmentTotal = scale2(adjustments.get(key));
            BigDecimal adjustedBudget = scale2(budgetAmount.add(adjustmentTotal));
            BigDecimal occupied = scale2(occupiedMap.get(key));
            BigDecimal incurred = scale2(incurredMap.get(key));
            BigDecimal available = scale2(adjustedBudget.subtract(occupied).subtract(incurred));
            BigDecimal executionRate = adjustedBudget.signum() > 0
                    ? incurred.divide(adjustedBudget, 4, RoundingMode.HALF_UP)
                    : null;
            boolean highlight = adjustedBudget.signum() > 0
                    ? executionRate.compareTo(threshold) > 0
                    : incurred.signum() > 0;
            if (highlight) {
                overBudgetCount++;
            }
            items.add(new ReportItem(key.projectId(), projectNames.get(key.projectId()),
                    key.subjectCode(), subjectNames.get(key.subjectCode()),
                    budgetAmount, adjustmentTotal, adjustedBudget, occupied, incurred,
                    available, executionRate, highlight));

            budgetTotal = scale2(budgetTotal.add(budgetAmount));
            adjustmentTotalSum = scale2(adjustmentTotalSum.add(adjustmentTotal));
            adjustedBudgetTotal = scale2(adjustedBudgetTotal.add(adjustedBudget));
            occupiedTotal = scale2(occupiedTotal.add(occupied));
            incurredTotal = scale2(incurredTotal.add(incurred));
            availableTotal = scale2(availableTotal.add(available));
        }

        ReportSummary summary = new ReportSummary(budgetTotal, adjustmentTotalSum, adjustedBudgetTotal,
                occupiedTotal, incurredTotal, availableTotal, overBudgetCount);
        ReportFilters filters = new ReportFilters(projectFilter, subjectFilter, phaseFilter, monthFilter);
        return new ReportResponse(filters, threshold, summary, items);
    }

    public ExcelExport exportExcel(String projectId, String subjectCode, String phase, String month) {
        ReportResponse report = budgetExecution(projectId, subjectCode, phase, month);
        String filename = "budget-execution-report-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".xlsx";
        return new ExcelExport(filename, buildExcel(report));
    }

    public byte[] buildExcel(ReportResponse report) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            for (int i = 0; i < COLUMN_WIDTHS.length; i++) {
                sheet.setColumnWidth(i, COLUMN_WIDTHS[i] * 256);
            }

            XSSFFont titleFont = (XSSFFont) workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            CellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFont(titleFont);
            titleStyle.setAlignment(HorizontalAlignment.CENTER);

            XSSFFont boldFont = (XSSFFont) workbook.createFont();
            boldFont.setBold(true);

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(boldFont);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            CellStyle infoStyle = workbook.createCellStyle();
            CellStyle textStyle = workbook.createCellStyle();

            short amountFormat = workbook.createDataFormat().getFormat("#,##0.00");
            CellStyle amountStyle = workbook.createCellStyle();
            amountStyle.setDataFormat(amountFormat);
            CellStyle ratioStyle = workbook.createCellStyle();
            ratioStyle.setDataFormat(workbook.createDataFormat().getFormat("0.00%"));
            CellStyle thresholdStyle = workbook.createCellStyle();
            thresholdStyle.setDataFormat(workbook.createDataFormat().getFormat("0.00"));

            XSSFColor warn = new XSSFColor(new byte[]{(byte) 0xE6, (byte) 0xA2, (byte) 0x3C}, null);
            CellStyle highlightTextStyle = workbook.createCellStyle();
            highlightTextStyle.setFillForegroundColor(warn);
            highlightTextStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle highlightAmountStyle = workbook.createCellStyle();
            highlightAmountStyle.setDataFormat(amountFormat);
            highlightAmountStyle.setFillForegroundColor(warn);
            highlightAmountStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            CellStyle highlightRatioStyle = workbook.createCellStyle();
            highlightRatioStyle.setDataFormat(workbook.createDataFormat().getFormat("0.00%"));
            highlightRatioStyle.setFillForegroundColor(warn);
            highlightRatioStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle summaryLabelStyle = workbook.createCellStyle();
            summaryLabelStyle.setFont(boldFont);
            CellStyle summaryAmountStyle = workbook.createCellStyle();
            summaryAmountStyle.setFont(boldFont);
            summaryAmountStyle.setDataFormat(amountFormat);

            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue(TITLE);
            titleCell.setCellStyle(titleStyle);
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, EXCEL_HEADERS.length - 1));

            Row infoRow = sheet.createRow(1);
            Cell infoCell = infoRow.createCell(0);
            infoCell.setCellValue(buildInfo(report));
            infoCell.setCellStyle(infoStyle);
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, EXCEL_HEADERS.length - 1));

            Row headerRow = sheet.createRow(2);
            for (int i = 0; i < EXCEL_HEADERS.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(EXCEL_HEADERS[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowIndex = 3;
            for (ReportItem item : report.items()) {
                boolean highlight = item.highlight();
                CellStyle text = highlight ? highlightTextStyle : textStyle;
                CellStyle amount = highlight ? highlightAmountStyle : amountStyle;
                Row row = sheet.createRow(rowIndex++);
                setText(row, 0, item.projectId(), text);
                setText(row, 1, item.projectName(), text);
                setText(row, 2, item.subjectCode(), text);
                setText(row, 3, item.subjectName(), text);
                setNumber(row, 4, item.budgetAmount(), amount);
                setNumber(row, 5, item.adjustmentTotal(), amount);
                setNumber(row, 6, item.adjustedBudget(), amount);
                setNumber(row, 7, item.occupied(), amount);
                setNumber(row, 8, item.incurred(), amount);
                setNumber(row, 9, item.available(), amount);
                if (item.executionRate() == null) {
                    setText(row, 10, "—", text);
                } else {
                    setNumber(row, 10, item.executionRate(),
                            highlight ? highlightRatioStyle : ratioStyle);
                }
                setText(row, 11, highlight ? "是" : "否", text);
            }

            ReportSummary summary = report.summary();
            Row totalRow = sheet.createRow(rowIndex++);
            setText(totalRow, 0, "合计", summaryLabelStyle);
            setNumber(totalRow, 4, summary.budgetTotal(), summaryAmountStyle);
            setNumber(totalRow, 5, summary.adjustmentTotal(), summaryAmountStyle);
            setNumber(totalRow, 6, summary.adjustedBudgetTotal(), summaryAmountStyle);
            setNumber(totalRow, 7, summary.occupiedTotal(), summaryAmountStyle);
            setNumber(totalRow, 8, summary.incurredTotal(), summaryAmountStyle);
            setNumber(totalRow, 9, summary.availableTotal(), summaryAmountStyle);

            Row overBudgetRow = sheet.createRow(rowIndex++);
            setText(overBudgetRow, 0, "超支科目数", summaryLabelStyle);
            Cell countCell = overBudgetRow.createCell(11);
            countCell.setCellValue(summary.overBudgetSubjectCount());
            countCell.setCellStyle(textStyle);

            Row thresholdRow = sheet.createRow(rowIndex);
            setText(thresholdRow, 0, "执行率阈值", summaryLabelStyle);
            setNumber(thresholdRow, 10, report.threshold(), thresholdStyle);

            workbook.write(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("生成报表 Excel 失败", ex);
        }
    }

    private String buildInfo(ReportResponse report) {
        ReportFilters filters = report.filters();
        return "筛选条件：项目=" + display(filters.projectId())
                + "；科目=" + display(filters.subjectCode())
                + "；阶段=" + display(filters.phase())
                + "；月份=" + display(filters.month())
                + "；执行率阈值=" + report.threshold().toPlainString();
    }

    private String display(String value) {
        return StringUtils.hasText(value) ? value : "全部";
    }

    private void setText(Row row, int index, String value, CellStyle style) {
        Cell cell = row.createCell(index);
        cell.setCellValue(value == null ? "" : value);
        cell.setCellStyle(style);
    }

    private void setNumber(Row row, int index, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(index);
        cell.setCellValue(value == null ? 0d : value.doubleValue());
        cell.setCellStyle(style);
    }

    private void addNonZeroKeys(Set<RowKey> keys, Map<RowKey, BigDecimal> values) {
        for (Map.Entry<RowKey, BigDecimal> entry : values.entrySet()) {
            if (entry.getValue() != null && entry.getValue().signum() != 0) {
                keys.add(entry.getKey());
            }
        }
    }

    private Map<RowKey, BigDecimal> toKeyMap(List<Object[]> rows) {
        Map<RowKey, BigDecimal> result = new HashMap<>();
        if (rows == null) {
            return result;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 3 || row[0] == null || row[1] == null) {
                continue;
            }
            result.put(new RowKey((String) row[0], (String) row[1]), toBigDecimal(row[2]));
        }
        return result;
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return ZERO;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(value.toString());
    }

    private BigDecimal scale2(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private record RowKey(String projectId, String subjectCode) {
    }

    public record ExcelExport(String filename, byte[] content) {
    }
}
