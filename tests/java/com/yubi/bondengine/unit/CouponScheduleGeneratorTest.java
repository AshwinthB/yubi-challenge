package com.yubi.bondengine.unit;

import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.schedule.CouponPeriod;
import com.yubi.bondengine.schedule.CouponSchedule;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;
import com.yubi.bondengine.schedule.UnsupportedStubException;
import com.yubi.bondengine.validation.BondValidator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CouponScheduleGeneratorTest {
    @Test
    void buildsTenChronologicalSemiannualPeriodsFromMaturity() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        assertEquals(10, schedule.periods().size());
        assertEquals(LocalDate.of(2025, 3, 15), schedule.periods().get(0).accrualStart());
        assertEquals(LocalDate.of(2025, 9, 15), schedule.periods().get(0).accrualEnd());
        assertEquals(LocalDate.of(2030, 3, 15),
                schedule.periods().get(schedule.periods().size() - 1).unadjustedDate());
        for (int index = 1; index < schedule.periods().size(); index++) {
            assertTrue(schedule.periods().get(index).unadjustedDate()
                    .isAfter(schedule.periods().get(index - 1).unadjustedDate()));
        }
    }

    @Test
    void rollsEveryDateToMonthEndWhenMaturityIsMonthEnd() {
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-EOM",
                2,
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2030, 2, 28),
                null,
                true,
                BusinessDayConvention.UNADJUSTED,
                "TEST");

        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        assertEquals(LocalDate.of(2029, 8, 31),
                schedule.periods().get(schedule.periods().size() - 2).unadjustedDate());
    }

    @Test
    void validatorAndGeneratorAgreeForNonMonthEndMaturitiesAcrossFrequenciesAndTerms() {
        BondValidator validator = new BondValidator();
        for (int frequency : new int[] {1, 2, 4}) {
            for (int years : new int[] {1, 5, 50}) {
                LocalDate maturity = LocalDate.of(2030, 6, 15);
                LocalDate issue = maturity.minusMonths(years * 12L);
                LocalDate firstCoupon = issue.plusMonths(12L / frequency);
                Bond bond = Prompt4TestFixtures.bond(
                        "BOND-NON-EOM-" + frequency + "-" + years,
                        frequency,
                        new BigDecimal("0.08"),
                        DayCountBasis.ACT_ACT_ICMA,
                        CouponAmountPolicy.FIXED_PER_PERIOD,
                        issue,
                        maturity,
                        firstCoupon,
                        true,
                        BusinessDayConvention.UNADJUSTED,
                        "TEST");

                assertTrue(validator.validate(bond).valid());
                CouponSchedule schedule = Prompt4TestFixtures.schedule(
                        bond, 2, Prompt4TestFixtures.calendar("TEST"));
                assertEquals(years * frequency, schedule.periods().size());
                for (int index = 0; index < schedule.periods().size(); index++) {
                    LocalDate expected = issue.plusMonths((long) (index + 1) * 12 / frequency);
                    assertEquals(expected, schedule.periods().get(index).unadjustedDate());
                }
            }
        }
    }

    @Test
    void validatorAndGeneratorAgreeForLeapYearMonthEndMaturityAcrossFrequencies() {
        BondValidator validator = new BondValidator();
        LocalDate maturity = LocalDate.of(2032, 2, 29);
        LocalDate issue = LocalDate.of(2027, 2, 28);
        for (int frequency : new int[] {1, 2, 4}) {
            int periods = 5 * frequency;
            int monthsPerPeriod = 12 / frequency;
            long firstMonthsBack = (long) (periods - 1) * monthsPerPeriod;
            YearMonth firstCouponMonth = YearMonth.from(maturity).minusMonths(firstMonthsBack);
            LocalDate firstCoupon = firstCouponMonth.atEndOfMonth();
            Bond bond = Prompt4TestFixtures.bond(
                    "BOND-LEAP-EOM-" + frequency,
                    frequency,
                    new BigDecimal("0.08"),
                    DayCountBasis.ACT_ACT_ICMA,
                    CouponAmountPolicy.FIXED_PER_PERIOD,
                    issue,
                    maturity,
                    firstCoupon,
                    true,
                    BusinessDayConvention.UNADJUSTED,
                    "TEST");

            assertTrue(validator.validate(bond).valid());
            CouponSchedule schedule = Prompt4TestFixtures.schedule(
                    bond, 2, Prompt4TestFixtures.calendar("TEST"));
            assertEquals(periods, schedule.periods().size());
            assertEquals(firstCoupon, schedule.periods().get(0).accrualEnd());
            for (int index = 0; index < schedule.periods().size(); index++) {
                int periodsBack = periods - index - 1;
                YearMonth month = YearMonth.from(maturity)
                        .minusMonths((long) periodsBack * monthsPerPeriod);
                assertEquals(month.atEndOfMonth(),
                        schedule.periods().get(index).unadjustedDate());
            }
        }
    }

    @Test
    void rejectsIssueDateOffTheRegularGridWithUnsupportedStubCode() {
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-STUB",
                2,
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 3, 16),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                BusinessDayConvention.UNADJUSTED,
                "TEST");
        CouponScheduleGenerator generator = new CouponScheduleGenerator(
                new com.yubi.bondengine.batch.EngineConfig(
                        com.yubi.bondengine.batch.ExecutionMode.BATCH, 2));

        UnsupportedStubException exception = assertThrows(
                UnsupportedStubException.class,
                () -> generator.generate(bond, Prompt4TestFixtures.calendar("TEST")));
        assertEquals(ValidationErrorCode.UNSUPPORTED_STUB, exception.errorCode());
    }

    @Test
    void rejectsFirstCouponDateThatDoesNotMatchTheGeneratedSchedule() {
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-FIRST",
                2,
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                LocalDate.of(2025, 9, 16),
                false,
                BusinessDayConvention.UNADJUSTED,
                "TEST");

        assertThrows(UnsupportedStubException.class,
                () -> Prompt4TestFixtures.schedule(
                        bond, 2, Prompt4TestFixtures.calendar("TEST")));
    }

    @Test
    void preservesZeroCouponFrequencyAndUsesConfiguredNotionalPeriodFrequency() {
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-ZERO",
                0,
                BigDecimal.ZERO,
                DayCountBasis.ACT_365F,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                BusinessDayConvention.UNADJUSTED,
                "TEST");

        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 4, Prompt4TestFixtures.calendar("TEST"));

        assertEquals(0, bond.couponFrequency());
        assertEquals(4, schedule.effectivePeriodFrequency());
        assertEquals(20, schedule.periods().size());
    }

    @Test
    void adjustsOnlyPaymentDateAndKeepsAccrualDateUnadjusted() {
        LocalDate holiday = LocalDate.of(2026, 6, 1);
        BusinessCalendar calendar = BusinessCalendar.of("TEST", Set.of(holiday));
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-HOLIDAY",
                2,
                new BigDecimal("0.08"),
                DayCountBasis.ACT_360,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 6, 1),
                LocalDate.of(2026, 12, 1),
                null,
                false,
                BusinessDayConvention.FOLLOWING,
                "TEST");

        CouponSchedule schedule = Prompt4TestFixtures.schedule(bond, 2, calendar);
        CouponPeriod holidayPeriod = schedule.periods().stream()
                .filter(period -> period.unadjustedDate().equals(holiday))
                .findFirst()
                .orElseThrow();

        assertEquals(holiday, holidayPeriod.accrualEnd());
        assertEquals(LocalDate.of(2026, 6, 2), holidayPeriod.paymentDate());
    }
}
