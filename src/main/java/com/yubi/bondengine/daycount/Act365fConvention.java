package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Implements ACT/365F: actual elapsed days divided by the fixed denominator 365. */
public final class Act365fConvention implements DayCountConvention {
    @Override
    public long dayCount(LocalDate start, LocalDate end) {
        return DayCountSupport.actualDays(start, end);
    }

    @Override
    public BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref) {
        return DayCountSupport.fraction(dayCount(start, end), 365);
    }
}
