package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Implements ACT/360: actual elapsed days divided by 360. */
public final class Act360Convention implements DayCountConvention {
    @Override
    public long dayCount(LocalDate start, LocalDate end) {
        return DayCountSupport.actualDays(start, end);
    }

    @Override
    public BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref) {
        return DayCountSupport.fraction(dayCount(start, end), 360);
    }
}
