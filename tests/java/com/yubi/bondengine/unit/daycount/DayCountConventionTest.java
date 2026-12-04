package com.yubi.bondengine.unit.daycount;

import com.yubi.bondengine.daycount.AccrualOutsideReferencePeriodException;
import com.yubi.bondengine.daycount.DayCountConvention;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.daycount.InvalidDateIntervalException;
import com.yubi.bondengine.daycount.MissingReferencePeriodException;
import com.yubi.bondengine.daycount.ReferencePeriod;
import com.yubi.bondengine.daycount.UnsupportedConventionException;
import com.yubi.bondengine.domain.DayCountBasis;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DayCountConventionTest {
    private static final DayCountRegistry REGISTRY = new DayCountRegistry();

    @Test
    void act360UsesActualDaysOver360() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_360);
        LocalDate start = LocalDate.of(2026, 1, 15);
        LocalDate end = LocalDate.of(2026, 7, 15);

        // Jan 15 to Feb 15 is 31 days; the next intervals are 28, 31, 30, 31 and 30: total 181.
        assertEquals(181, convention.dayCount(start, end));
        assertDecimalEquals(divide(181, 360), convention.yearFraction(start, end, null));
    }

    @Test
    void act365fUsesActualDaysOverFixed365() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_365F);
        LocalDate start = LocalDate.of(2026, 1, 15);
        LocalDate end = LocalDate.of(2026, 7, 15);

        // The same calendar intervals sum to 181 actual days; ACT/365F always uses 365 as denominator.
        assertEquals(181, convention.dayCount(start, end));
        assertDecimalEquals(divide(181, 365), convention.yearFraction(start, end, null));
    }

    @Test
    void thirty360UsAdjustsBothThirtyFirstDates() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.THIRTY_360_US);
        LocalDate start = LocalDate.of(2026, 1, 31);
        LocalDate end = LocalDate.of(2026, 7, 31);

        // D1=31 becomes 30 and D2=31 becomes 30; 30*6 + (30-30) = 180 days.
        assertEquals(180, convention.dayCount(start, end));
        assertDecimalEquals(new BigDecimal("0.5"), convention.yearFraction(start, end, null));
    }

    @Test
    void thirty360UsAppliesTheFebruaryEndRule() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.THIRTY_360_US);
        LocalDate start = LocalDate.of(2026, 2, 28);
        LocalDate end = LocalDate.of(2026, 8, 31);

        // Feb 28 is month-end, so D1 becomes 30; D2=31 then becomes 30; 30*6 + (30-30) = 180.
        assertEquals(180, convention.dayCount(start, end));
        assertDecimalEquals(new BigDecimal("0.5"), convention.yearFraction(start, end, null));
    }

    @Test
    void thirtyE360DoesNotApplyTheFebruaryRule() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.THIRTY_E_360);
        LocalDate start = LocalDate.of(2026, 2, 28);
        LocalDate end = LocalDate.of(2026, 8, 31);

        // D1 stays 28; European D2=31 becomes 30; 30*6 + (30-28) = 182 days.
        assertEquals(182, convention.dayCount(start, end));
        assertDecimalEquals(divide(182, 360), convention.yearFraction(start, end, null));
    }

    @Test
    void actActIsdaSplitsAtTheLeapYearBoundary() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_ACT_ISDA);
        LocalDate start = LocalDate.of(2027, 12, 1);
        LocalDate end = LocalDate.of(2028, 3, 1);
        BigDecimal expected = divide(31, 365).add(divide(60, 366), MathContext.DECIMAL128);

        // Dec 1 to Jan 1 is 31 days in 2027; Jan 1 to Mar 1 is 31+29=60 days in leap year 2028.
        assertEquals(91, convention.dayCount(start, end));
        assertDecimalEquals(expected, convention.yearFraction(start, end, null));
    }

    @Test
    void actActIsdaSplitsEvenWhenOnlyOneDayFallsOnEachSide() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_ACT_ISDA);
        LocalDate start = LocalDate.of(2019, 12, 31);
        LocalDate end = LocalDate.of(2020, 1, 2);
        BigDecimal expected = divide(1, 365).add(divide(1, 366), MathContext.DECIMAL128);

        // The half-open interval contains Dec 31 (one 2019 day) and Jan 1 (one 2020 leap-year day).
        assertEquals(2, convention.dayCount(start, end));
        assertDecimalEquals(expected, convention.yearFraction(start, end, null));
    }

    @Test
    void actActIcmaUsesTheReferenceCouponPeriodAndFrequency() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_ACT_ICMA);
        LocalDate start = LocalDate.of(2026, 3, 15);
        LocalDate end = LocalDate.of(2026, 6, 15);
        ReferencePeriod reference = new ReferencePeriod(
                LocalDate.of(2026, 3, 15), LocalDate.of(2026, 9, 15), 2);

        // Accrual days are 31+30+31=92; the reference period is 184 days; 92/(2*184)=0.25.
        assertEquals(92, convention.dayCount(start, end));
        assertDecimalEquals(new BigDecimal("0.25"), convention.yearFraction(start, end, reference));
    }

    @Test
    void actActIcmaRequiresAReferencePeriodForNonzeroAccrual() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_ACT_ICMA);

        assertThrows(MissingReferencePeriodException.class, () -> convention.yearFraction(
                LocalDate.of(2026, 3, 15), LocalDate.of(2026, 6, 15), null));
    }

    @Test
    void actActIcmaRejectsAccrualOutsideTheReferencePeriod() {
        DayCountConvention convention = REGISTRY.get(DayCountBasis.ACT_ACT_ICMA);
        ReferencePeriod reference = new ReferencePeriod(
                LocalDate.of(2026, 3, 15), LocalDate.of(2026, 9, 15), 2);

        assertThrows(AccrualOutsideReferencePeriodException.class, () -> convention.yearFraction(
                LocalDate.of(2026, 3, 14), LocalDate.of(2026, 6, 15), reference));
    }

    @Test
    void everyConventionReturnsZeroForAnEmptyInterval() {
        LocalDate date = LocalDate.of(2026, 5, 31);

        // Equal endpoints contain no elapsed days, so every numerator is zero and every fraction is zero.
        for (DayCountConvention convention : REGISTRY.conventions().values()) {
            assertEquals(0, convention.dayCount(date, date));
            assertDecimalEquals(BigDecimal.ZERO, convention.yearFraction(date, date, null));
        }
    }

    @Test
    void everyConventionRejectsReversedIntervals() {
        LocalDate later = LocalDate.of(2026, 7, 15);
        LocalDate earlier = LocalDate.of(2026, 1, 15);

        // Reversing the endpoints violates the shared interval contract before any convention formula applies.
        for (DayCountConvention convention : REGISTRY.conventions().values()) {
            assertThrows(InvalidDateIntervalException.class, () -> convention.dayCount(later, earlier));
            assertThrows(InvalidDateIntervalException.class,
                    () -> convention.yearFraction(later, earlier, null));
        }
    }

    @Test
    void registryRejectsAnUnknownOrNullBasis() {
        assertEquals(6, REGISTRY.conventions().size());
        assertTrue(REGISTRY.conventions().containsKey(DayCountBasis.THIRTY_360_US));
        assertThrows(UnsupportedConventionException.class, () -> REGISTRY.get(null));
    }

    private static BigDecimal divide(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), MathContext.DECIMAL128);
    }

    private static void assertDecimalEquals(BigDecimal expected, BigDecimal actual) {
        assertEquals(0, expected.compareTo(actual),
                () -> "Expected " + expected.toPlainString() + " but was " + actual.toPlainString());
    }
}
