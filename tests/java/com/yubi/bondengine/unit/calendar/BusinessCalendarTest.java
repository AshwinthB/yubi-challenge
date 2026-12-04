package com.yubi.bondengine.unit.calendar;

import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.calendar.UnknownCalendarException;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.io.CsvFormatException;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BusinessCalendarTest {
    @Test
    void appliesFollowingPrecedingAndModifiedFollowingToSunday() {
        BusinessCalendar calendar = BusinessCalendar.of("WEEKEND_ONLY", Set.of());
        LocalDate sunday = LocalDate.of(2026, 5, 31);

        // Sunday advances to Monday June 1; because that changes month, modified-following uses Friday May 29.
        assertEquals(LocalDate.of(2026, 6, 1), calendar.adjust(sunday, BusinessDayConvention.FOLLOWING));
        assertEquals(LocalDate.of(2026, 5, 29),
                calendar.adjust(sunday, BusinessDayConvention.MODIFIED_FOLLOWING));
        assertEquals(LocalDate.of(2026, 5, 29), calendar.adjust(sunday, BusinessDayConvention.PRECEDING));
    }

    @Test
    void unadjustedKeepsTheOriginalWeekendDate() {
        BusinessCalendar calendar = BusinessCalendar.of("WEEKEND_ONLY", Set.of());
        LocalDate sunday = LocalDate.of(2026, 5, 31);

        assertEquals(sunday, calendar.adjust(sunday, BusinessDayConvention.UNADJUSTED));
    }

    @Test
    void loadsTheHolidayInDataFileAndMovesFollowingToTuesday() throws Exception {
        BusinessCalendar calendar = BusinessCalendar.load("TEST");
        LocalDate holidayMonday = LocalDate.of(2026, 6, 1);

        // The CSV marks Monday June 1 as a holiday; Tuesday June 2 is the first following business day.
        assertFalse(calendar.isBusinessDay(holidayMonday));
        assertEquals(LocalDate.of(2026, 6, 2),
                calendar.adjust(holidayMonday, BusinessDayConvention.FOLLOWING));
    }

    @Test
    void keepsCalendarsIndependentWhenLoadingHolidayRows() throws Exception {
        String csv = "calendar_id,date\nTEST,2026-06-01\nOTHER,2026-06-02\n";
        BusinessCalendar calendar = BusinessCalendar.fromCsv("TEST", new StringReader(csv));

        assertTrue(calendar.isBusinessDay(LocalDate.of(2026, 6, 2)));
        assertFalse(calendar.isBusinessDay(LocalDate.of(2026, 6, 1)));
    }

    @Test
    void throwsForAnUnknownCalendarId() {
        String csv = "calendar_id,date\nTEST,2026-06-01\n";

        assertThrows(UnknownCalendarException.class,
                () -> BusinessCalendar.fromCsv("MISSING", new StringReader(csv)));
    }

    @Test
    void reportsHolidayDateErrorsWithTheirCsvLineNumber() {
        String csv = "calendar_id,date\nTEST,not-a-date\n";

        CsvFormatException exception = assertThrows(CsvFormatException.class,
                () -> BusinessCalendar.fromCsv("TEST", new StringReader(csv)));

        assertEquals(2, exception.lineNumber());
    }
}
