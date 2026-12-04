package com.yubi.bondengine.calendar;

public class UnknownCalendarException extends IllegalArgumentException {
    public UnknownCalendarException(String calendarId) {
        super("Unknown business calendar: " + calendarId);
    }
}
