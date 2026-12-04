package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;

/** Implements ACT/ACT ISDA by splitting actual days at each January 1 boundary. */
public final class ActActIsdaConvention implements DayCountConvention {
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

        BigDecimal total = BigDecimal.ZERO;
        LocalDate pieceStart = start;
        while (pieceStart.isBefore(end)) {
            LocalDate yearBoundary = pieceStart.getYear() == LocalDate.MAX.getYear()
                    ? end
                    : LocalDate.of(pieceStart.getYear() + 1, 1, 1);
            LocalDate pieceEnd = yearBoundary.isBefore(end) ? yearBoundary : end;
            long pieceDays = ChronoUnit.DAYS.between(pieceStart, pieceEnd);
            int yearLength = Year.isLeap(pieceStart.getYear()) ? 366 : 365;
            total = total.add(
                    DayCountSupport.fraction(pieceDays, yearLength),
                    DayCountSupport.MATH_CONTEXT);
            pieceStart = pieceEnd;
        }
        return total;
    }
}
