package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Implements THIRTY_E_360, the European 30E/360 convention (Excel/LibreOffice basis 4). */
public final class ThirtyE360Convention implements DayCountConvention {
    @Override
    public long dayCount(LocalDate start, LocalDate end) {
        DayCountSupport.validateInterval(start, end);
        int day1 = start.getDayOfMonth() == 31 ? 30 : start.getDayOfMonth();
        int day2 = end.getDayOfMonth() == 31 ? 30 : end.getDayOfMonth();

        return DayCountSupport.thirty360Days(
                start.getYear(), start.getMonthValue(), day1,
                end.getYear(), end.getMonthValue(), day2);
    }

    @Override
    public BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref) {
        return DayCountSupport.fraction(dayCount(start, end), 360);
    }
}
