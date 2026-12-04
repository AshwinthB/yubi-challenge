package com.yubi.bondengine.calendar;

import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvRecord;
import com.yubi.bondengine.io.CsvTable;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves configured holidays; calendars without holiday rows use weekends only.
 */
public final class BusinessCalendarProvider {
    private static final List<String> HEADERS = List.of("calendar_id", "date");
    private final Map<String, BusinessCalendar> calendars;

    private BusinessCalendarProvider(Map<String, BusinessCalendar> calendars) {
        this.calendars = Map.copyOf(calendars);
    }

    public static BusinessCalendarProvider load(Path holidaysCsv) throws IOException {
        try (Reader reader = Files.newBufferedReader(holidaysCsv, StandardCharsets.UTF_8)) {
            return fromCsv(reader);
        }
    }

    public static BusinessCalendarProvider fromCsv(Reader reader) throws IOException {
        CsvTable table = new CsvReader().read(reader, HEADERS);
        int calendarColumn = table.headers().indexOf("calendar_id");
        int dateColumn = table.headers().indexOf("date");
        Map<String, Set<LocalDate>> holidaysByCalendar = new HashMap<>();
        for (CsvRecord row : table.records()) {
            String calendarId = row.fields().get(calendarColumn);
            String dateValue = row.fields().get(dateColumn);
            if (calendarId.isBlank() || dateValue.isBlank()) {
                throw new IllegalArgumentException(
                        "Holiday row " + row.lineNumber() + " requires calendar_id and date");
            }
            try {
                holidaysByCalendar.computeIfAbsent(calendarId, ignored -> new HashSet<>())
                        .add(LocalDate.parse(dateValue));
            } catch (DateTimeParseException exception) {
                throw new IllegalArgumentException(
                        "Holiday date must use ISO yyyy-MM-dd at row " + row.lineNumber(),
                        exception);
            }
        }
        Map<String, BusinessCalendar> calendars = new HashMap<>();
        holidaysByCalendar.forEach((id, holidays) ->
                calendars.put(id, BusinessCalendar.of(id, holidays)));
        return new BusinessCalendarProvider(calendars);
    }

    public BusinessCalendar resolve(String calendarId) {
        if (calendarId == null || calendarId.isBlank()) {
            throw new IllegalArgumentException("calendarId must not be blank");
        }
        return calendars.getOrDefault(calendarId, BusinessCalendar.of(calendarId, Set.of()));
    }
}
