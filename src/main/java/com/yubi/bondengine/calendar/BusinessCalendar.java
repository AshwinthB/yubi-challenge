package com.yubi.bondengine.calendar;

import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.io.CsvFormatException;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvRecord;
import com.yubi.bondengine.io.CsvTable;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Business-day rules for one explicitly identified calendar.
 * Weekends are Saturday and Sunday; public holidays come from the calendar's CSV rows.
 */
public final class BusinessCalendar {
    private static final List<String> REQUIRED_HEADERS = List.of("calendar_id", "date");
    private static final Path DEFAULT_HOLIDAY_FILE = Path.of("data", "holidays.csv");

    private final String calendarId;
    private final Set<LocalDate> holidays;

    private BusinessCalendar(String calendarId, Set<LocalDate> holidays) {
        if (calendarId == null || calendarId.isBlank()) {
            throw new IllegalArgumentException("calendarId must not be blank");
        }
        this.calendarId = calendarId;
        this.holidays = Set.copyOf(Objects.requireNonNull(holidays, "holidays must not be null"));
    }

    /**
     * Explicitly registers a calendar in code, including calendars that currently have no holidays.
     */
    public static BusinessCalendar of(String calendarId, Set<LocalDate> holidays) {
        return new BusinessCalendar(calendarId, holidays);
    }

    /**
     * Loads a calendar ID from the default data/holidays.csv file.
     */
    public static BusinessCalendar load(String calendarId) throws IOException {
        return load(DEFAULT_HOLIDAY_FILE, calendarId);
    }

    /**
     * Loads one calendar from a CSV file with required columns calendar_id and date.
     */
    public static BusinessCalendar load(Path holidaysCsv, String calendarId) throws IOException {
        Objects.requireNonNull(holidaysCsv, "holidaysCsv must not be null");
        try (Reader reader = Files.newBufferedReader(holidaysCsv, StandardCharsets.UTF_8)) {
            return fromCsv(calendarId, reader);
        }
    }

    public static BusinessCalendar fromCsv(String calendarId, Reader input) throws IOException {
        if (calendarId == null || calendarId.isBlank()) {
            throw new IllegalArgumentException("calendarId must not be blank");
        }
        CsvTable table = new CsvReader().read(input, REQUIRED_HEADERS);
        int calendarColumn = table.headers().indexOf("calendar_id");
        int dateColumn = table.headers().indexOf("date");
        Set<LocalDate> holidays = new HashSet<>();
        boolean calendarFound = false;

        for (CsvRecord row : table.records()) {
            String rowCalendarId = row.fields().get(calendarColumn);
            String dateValue = row.fields().get(dateColumn);
            if (rowCalendarId.isBlank()) {
                throw new CsvFormatException(row.lineNumber(), "calendar_id must not be blank");
            }
            if (dateValue.isBlank()) {
                throw new CsvFormatException(row.lineNumber(), "date must not be blank");
            }
            LocalDate holiday;
            try {
                holiday = LocalDate.parse(dateValue);
            } catch (DateTimeParseException exception) {
                throw new CsvFormatException(row.lineNumber(),
                        "date must use ISO yyyy-MM-dd format: " + dateValue, exception);
            }
            if (calendarId.equals(rowCalendarId)) {
                calendarFound = true;
                holidays.add(holiday);
            }
        }

        if (!calendarFound) {
            throw new UnknownCalendarException(calendarId);
        }
        return new BusinessCalendar(calendarId, holidays);
    }

    public String calendarId() {
        return calendarId;
    }

    public Set<LocalDate> holidays() {
        return holidays;
    }

    public boolean isBusinessDay(LocalDate date) {
        Objects.requireNonNull(date, "date must not be null");
        DayOfWeek dayOfWeek = date.getDayOfWeek();
        return dayOfWeek != DayOfWeek.SATURDAY
                && dayOfWeek != DayOfWeek.SUNDAY
                && !holidays.contains(date);
    }

    public LocalDate adjust(LocalDate date, BusinessDayConvention convention) {
        Objects.requireNonNull(date, "date must not be null");
        Objects.requireNonNull(convention, "convention must not be null");

        return switch (convention) {
            case UNADJUSTED -> date;
            case FOLLOWING -> following(date);
            case PRECEDING -> preceding(date);
            case MODIFIED_FOLLOWING -> modifiedFollowing(date);
        };
    }

    private LocalDate modifiedFollowing(LocalDate date) {
        LocalDate following = following(date);
        return YearMonth.from(following).equals(YearMonth.from(date))
                ? following
                : preceding(date);
    }

    private LocalDate following(LocalDate date) {
        LocalDate adjusted = date;
        while (!isBusinessDay(adjusted)) {
            adjusted = adjusted.plusDays(1);
        }
        return adjusted;
    }

    private LocalDate preceding(LocalDate date) {
        LocalDate adjusted = date;
        while (!isBusinessDay(adjusted)) {
            adjusted = adjusted.minusDays(1);
        }
        return adjusted;
    }
}
