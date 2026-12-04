package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

final class DayCountSupport {
    static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;

    private DayCountSupport() {
    }

    static void validateInterval(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Start and end dates must not be null");
        }
        if (end.isBefore(start)) {
            throw new InvalidDateIntervalException("End date must not be before start date: "
                    + start + " -> " + end);
        }
    }

    static long actualDays(LocalDate start, LocalDate end) {
        validateInterval(start, end);
        return ChronoUnit.DAYS.between(start, end);
    }

    static BigDecimal fraction(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), MATH_CONTEXT);
    }

    static long thirty360Days(
            int year1, int month1, int day1, int year2, int month2, int day2) {
        return 360L * (year2 - year1) + 30L * (month2 - month1) + (day2 - day1);
    }
}
