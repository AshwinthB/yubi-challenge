package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Implements regular-period ACT/ACT ICMA using the reference coupon period and frequency. */
public final class ActActIcmaConvention implements DayCountConvention {
    @Override
    public long dayCount(LocalDate start, LocalDate end) {
        return DayCountSupport.actualDays(start, end);
    }

    @Override
    public BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref) {
        DayCountSupport.validateInterval(start, end);
        if (start.equals(end)) {
            return BigDecimal.ZERO;
        }
        if (ref == null) {
            throw new MissingReferencePeriodException("ACT/ACT ICMA requires a reference coupon period");
        }
        if (start.isBefore(ref.start()) || end.isAfter(ref.end())) {
            throw new AccrualOutsideReferencePeriodException(start, end, ref);
        }

        long accrualDays = DayCountSupport.actualDays(start, end);
        long referenceDays = DayCountSupport.actualDays(ref.start(), ref.end());
        long denominator = Math.multiplyExact((long) ref.frequency(), referenceDays);
        return DayCountSupport.fraction(accrualDays, denominator);
    }
}
