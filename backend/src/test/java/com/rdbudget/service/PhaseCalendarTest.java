package com.rdbudget.service;

import com.rdbudget.common.PhaseCalendar;
import com.rdbudget.dto.ProjectDtos.PhaseMonthsDto;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhaseCalendarTest {

    @Test
    void splitsR27001IntoTwelveMonthsAcrossFourPhases() {
        List<PhaseMonthsDto> phases = PhaseCalendar.split(
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 4, 30),
                LocalDate.of(2026, 7, 31),
                LocalDate.of(2026, 9, 30),
                LocalDate.of(2026, 12, 31));

        assertEquals(4, phases.size());
        assertEquals("KO-TR4", phases.get(0).phase());
        assertEquals(List.of("2026-01", "2026-02", "2026-03", "2026-04"), phases.get(0).months());
        assertEquals("TR4-T0", phases.get(1).phase());
        assertEquals(List.of("2026-05", "2026-06", "2026-07"), phases.get(1).months());
        assertEquals("T0-TR5", phases.get(2).phase());
        assertEquals(List.of("2026-08", "2026-09"), phases.get(2).months());
        assertEquals("TR5-维护", phases.get(3).phase());
        assertEquals(List.of("2026-10", "2026-11", "2026-12"), phases.get(3).months());
        int total = phases.stream().mapToInt(p -> p.months().size()).sum();
        assertEquals(12, total);
    }

    @Test
    void returnsEmptyMonthsWhenDatesMissing() {
        List<PhaseMonthsDto> phases = PhaseCalendar.split(null, null, null, null, null);

        assertEquals(4, phases.size());
        phases.forEach(phase -> assertTrue(phase.months().isEmpty()));
    }

    @Test
    void omitsInvertedOrPartialRanges() {
        List<PhaseMonthsDto> phases = PhaseCalendar.split(
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 20),
                LocalDate.of(2026, 1, 25),
                LocalDate.of(2026, 1, 28),
                LocalDate.of(2026, 3, 5));

        assertEquals(List.of("2026-01"), phases.get(0).months());
        assertTrue(phases.get(1).months().isEmpty());
        assertTrue(phases.get(2).months().isEmpty());
        assertEquals(List.of("2026-02", "2026-03"), phases.get(3).months());
    }
}
