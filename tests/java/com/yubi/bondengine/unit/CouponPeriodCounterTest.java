package com.yubi.bondengine.unit;

import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.schedule.CouponSchedule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CouponPeriodCounterTest {
    @Test
    void calculatesActualIcmaCountsForJuneSettlement() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, LocalDate.of(2026, 6, 15));

        assertEquals(LocalDate.of(2026, 3, 15), counts.previousCouponDate());
        assertEquals(LocalDate.of(2026, 9, 15), counts.nextCouponDate());
        assertEquals(new BigDecimal("92"), counts.aDays());
        assertEquals(new BigDecimal("184"), counts.eDays());
        assertEquals(new BigDecimal("92"), counts.dscDays());
    }

    @Test
    void calculatesThirty360UsCountsForJuneSettlement() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.THIRTY_360_US, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, LocalDate.of(2026, 6, 15));

        assertEquals(new BigDecimal("90"), counts.aDays());
        assertEquals(new BigDecimal("180"), counts.eDays());
        assertEquals(new BigDecimal("90"), counts.dscDays());
    }

    @Test
    void calculatesAct365FrequencyPeriodAsAnExactDecimal() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_365F, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, LocalDate.of(2026, 6, 15));

        assertEquals(new BigDecimal("182.5"), counts.eDays());
    }

    @Test
    void act360UsesActualAccrualAndDscWithFrequencyBasedPeriodLength() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_360, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, LocalDate.of(2026, 6, 15));

        assertEquals(new BigDecimal("92"), counts.aDays());
        assertEquals(new BigDecimal("180"), counts.eDays());
        assertEquals(new BigDecimal("92"), counts.dscDays());
    }

    @Test
    void settlementOnCouponDateUsesThatDateAsPcdAndHasZeroAccruedDays() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ISDA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));
        LocalDate settlementDate = LocalDate.of(2026, 9, 15);

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, settlementDate);

        assertEquals(settlementDate, counts.previousCouponDate());
        assertEquals(new BigDecimal("0"), counts.aDays());
        assertEquals(LocalDate.of(2027, 3, 15), counts.nextCouponDate());
    }

    @Test
    void preservesNegativeThirtyEDscFromTheSpecifiedEminusAFormula() {
        Bond bond = new Bond(
                "BOND-001100",
                "USD",
                new BigDecimal("1000000000"),
                new BigDecimal("0.475224"),
                4,
                LocalDate.of(2055, 11, 30),
                LocalDate.of(2056, 2, 29),
                LocalDate.of(2065, 11, 30),
                DayCountBasis.THIRTY_E_360,
                CouponAmountPolicy.ACCRUAL_BASED,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "USD",
                false,
                new BigDecimal("120"));
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("USD"));

        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, LocalDate.of(2062, 5, 29));

        assertEquals(LocalDate.of(2062, 2, 28), counts.previousCouponDate());
        assertEquals(LocalDate.of(2062, 5, 30), counts.nextCouponDate());
        assertEquals(new BigDecimal("91"), counts.aDays());
        assertEquals(new BigDecimal("90"), counts.eDays());
        assertEquals(new BigDecimal("-1"), counts.dscDays());
    }
}
