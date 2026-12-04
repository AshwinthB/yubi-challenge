package com.yubi.bondengine.unit;

import com.yubi.bondengine.accrual.AccruedInterestCalculator;
import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.cashflow.CashFlowGenerator;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.schedule.CouponSchedule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CashFlowAndAccruedInterestTest {
    private final DayCountRegistry dayCountRegistry = new DayCountRegistry();
    private final CashFlowGenerator cashFlowGenerator = new CashFlowGenerator(dayCountRegistry);
    private final AccruedInterestCalculator accruedInterestCalculator =
            new AccruedInterestCalculator(
                    new CouponPeriodCounter(dayCountRegistry), dayCountRegistry);

    @Test
    void generatesTenCouponsOfFourAndRedeemsPrincipalOnceAtMaturity() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));

        List<CashFlow> flows = cashFlowGenerator.generate(bond, schedule);

        assertEquals(10, flows.size());
        assertEquals(new BigDecimal("4.00"), flows.get(0).couponAmount());
        CashFlow last = flows.get(flows.size() - 1);
        assertEquals(new BigDecimal("4.00"), last.couponAmount());
        assertEquals(new BigDecimal("100"), last.principalAmount());
        assertEquals(new BigDecimal("104.00"), last.total());
        assertEquals(1, flows.stream()
                .filter(flow -> flow.principalAmount().signum() > 0)
                .count());
        BigDecimal coupons = flows.stream()
                .map(CashFlow::couponAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, coupons.compareTo(new BigDecimal("40")));
        for (CashFlow flow : flows) {
            assertTrue(!flow.unadjustedDate().isAfter(bond.maturityDate()));
        }
    }

    @Test
    void accruedInterestIsTwoOnJuneFifteenthForIcmaAndUsThirty360() {
        LocalDate settlementDate = LocalDate.of(2026, 6, 15);
        Bond icmaBond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule icmaSchedule = Prompt4TestFixtures.schedule(
                icmaBond, 2, Prompt4TestFixtures.calendar("TEST"));
        Bond usBond = Prompt4TestFixtures.regularBond(
                DayCountBasis.THIRTY_360_US, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule usSchedule = Prompt4TestFixtures.schedule(
                usBond, 2, Prompt4TestFixtures.calendar("TEST"));

        assertEquals(new BigDecimal("2.00"),
                accruedInterestCalculator.calculate(icmaBond, icmaSchedule, settlementDate));
        assertEquals(new BigDecimal("2.00"),
                accruedInterestCalculator.calculate(usBond, usSchedule, settlementDate));
    }

    @Test
    void accrualBasedCouponAndAccruedInterestUseTheDayCountFraction() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.ACCRUAL_BASED);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));
        List<CashFlow> flows = cashFlowGenerator.generate(bond, schedule);
        BigDecimal accrued = accruedInterestCalculator.calculate(
                bond, schedule, LocalDate.of(2026, 6, 15));

        assertEquals(0, new BigDecimal("4.00").compareTo(flows.get(0).couponAmount()));
        assertEquals(0, new BigDecimal("2.00").compareTo(accrued));
    }

    @Test
    void couponDateHasZeroAccruedInterestAndSevenStrictlyFutureFlows() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));
        LocalDate settlementDate = LocalDate.of(2026, 9, 15);
        PricingRequest request = new PricingRequest(
                bond, settlementDate, new BigDecimal("0.04"), null, KernelType.REFERENCE);

        assertEquals(BigDecimal.ZERO,
                accruedInterestCalculator.calculate(bond, schedule, settlementDate));
        List<CashFlow> futureFlows = cashFlowGenerator.generateFuture(request, schedule);
        assertEquals(7, futureFlows.size());
        assertTrue(futureFlows.stream()
                .allMatch(flow -> flow.unadjustedDate().isAfter(settlementDate)));
    }

    @Test
    void juneSettlementHasEightFutureCashFlows() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));
        LocalDate settlementDate = LocalDate.of(2026, 6, 15);
        PricingRequest request = new PricingRequest(
                bond, settlementDate, new BigDecimal("0.04"), null, KernelType.REFERENCE);

        assertEquals(8, cashFlowGenerator.generateFuture(request, schedule).size());
    }

    @Test
    void zeroCouponHasNoCouponCashFlowsAndNoAccruedInterest() {
        Bond bond = Prompt4TestFixtures.bond(
                "BOND-ZERO",
                0,
                BigDecimal.ZERO,
                DayCountBasis.ACT_365F,
                CouponAmountPolicy.ACCRUAL_BASED,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                com.yubi.bondengine.domain.BusinessDayConvention.UNADJUSTED,
                "TEST");
        CouponSchedule schedule = Prompt4TestFixtures.schedule(
                bond, 2, Prompt4TestFixtures.calendar("TEST"));
        List<CashFlow> flows = cashFlowGenerator.generate(bond, schedule);
        BigDecimal accrued = accruedInterestCalculator.calculate(
                bond, schedule, LocalDate.of(2026, 6, 15));

        assertTrue(flows.stream().allMatch(flow -> flow.couponAmount().signum() == 0));
        assertEquals(1, flows.stream().filter(flow -> flow.principalAmount().signum() > 0).count());
        assertEquals(BigDecimal.ZERO, accrued);
    }

    @Test
    void flowOnSettlementIsExcludedEvenIfItsAdjustedPaymentDateIsLater() {
        LocalDate settlementDate = LocalDate.of(2026, 6, 1);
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
                com.yubi.bondengine.domain.BusinessDayConvention.FOLLOWING,
                "TEST");
        var calendar = com.yubi.bondengine.calendar.BusinessCalendar.of(
                "TEST", Set.of(settlementDate));
        CouponSchedule schedule = Prompt4TestFixtures.schedule(bond, 2, calendar);
        PricingRequest request = new PricingRequest(
                bond, settlementDate, new BigDecimal("0.04"), null, KernelType.REFERENCE);

        List<CashFlow> futureFlows = cashFlowGenerator.generateFuture(request, schedule);

        assertTrue(futureFlows.stream()
                .noneMatch(flow -> flow.unadjustedDate().equals(settlementDate)));
        assertTrue(futureFlows.stream()
                .allMatch(flow -> flow.unadjustedDate().isAfter(settlementDate)));
    }
}
