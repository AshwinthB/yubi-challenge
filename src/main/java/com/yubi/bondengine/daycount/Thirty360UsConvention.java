package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Implements THIRTY_360_US, the US NASD convention (Excel/LibreOffice basis 0). */
public final class Thirty360UsConvention implements DayCountConvention {
    @Override
    public long dayCount(LocalDate start, LocalDate end) {
        DayCountSupport.validateInterval(start, end);
        int day1 = start.getDayOfMonth();
        int day2 = end.getDayOfMonth();
        boolean firstDateIsFebruaryEnd = isLastDayOfFebruary(start);
        boolean secondDateIsFebruaryEnd = isLastDayOfFebruary(end);

        if (firstDateIsFebruaryEnd) {
            day1 = 30;
            if (secondDateIsFebruaryEnd) {
                day2 = 30;
            }
        }
        if (day1 == 31) {
            day1 = 30;
        }
        if (day2 == 31 && day1 >= 30) {
            day2 = 30;
        }

        return DayCountSupport.thirty360Days(
                start.getYear(), start.getMonthValue(), day1,
                end.getYear(), end.getMonthValue(), day2);
    }

    @Override
    public BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref) {
        return DayCountSupport.fraction(dayCount(start, end), 360);
    }

    private static boolean isLastDayOfFebruary(LocalDate date) {
        return date.getMonthValue() == 2 && date.getDayOfMonth() == date.lengthOfMonth();
    }
}
