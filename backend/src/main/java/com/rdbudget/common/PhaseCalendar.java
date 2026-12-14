package com.rdbudget.common;

import com.rdbudget.dto.ProjectDtos.PhaseMonthsDto;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class PhaseCalendar {

    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM");

    private PhaseCalendar() {
    }

    public static List<PhaseMonthsDto> split(LocalDate charterDate, LocalDate tr4Date,
                                             LocalDate t0Date, LocalDate tr5Date, LocalDate ewpDate) {
        List<PhaseMonthsDto> result = new ArrayList<>();
        result.add(new PhaseMonthsDto(DomainConstants.PHASES.get(0), range(charterDate, tr4Date, false)));
        result.add(new PhaseMonthsDto(DomainConstants.PHASES.get(1), range(tr4Date, t0Date, true)));
        result.add(new PhaseMonthsDto(DomainConstants.PHASES.get(2), range(t0Date, tr5Date, true)));
        result.add(new PhaseMonthsDto(DomainConstants.PHASES.get(3), range(tr5Date, ewpDate, true)));
        return result;
    }

    private static List<String> range(LocalDate startBoundary, LocalDate endBoundary, boolean skipStartMonth) {
        List<String> months = new ArrayList<>();
        if (startBoundary == null || endBoundary == null) {
            return months;
        }
        YearMonth start = YearMonth.from(startBoundary);
        if (skipStartMonth) {
            start = start.plusMonths(1);
        }
        YearMonth end = YearMonth.from(endBoundary);
        if (end.isBefore(start)) {
            return months;
        }
        for (YearMonth cursor = start; !cursor.isAfter(end); cursor = cursor.plusMonths(1)) {
            months.add(cursor.format(MONTH_FORMAT));
        }
        return months;
    }
}
