package com.yubi.bondengine.invariants;

import com.yubi.bondengine.accrual.AccruedInterestCalculator;
import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.cashflow.CashFlowGenerator;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.BigDecimalMath;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.risk.RiskCalculator;
import com.yubi.bondengine.schedule.CouponSchedule;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolveStatus;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Prompt11InvariantTest {
    private static final long SEED = 20261204L;
    private static final int CASES = 2_000;
    private static final BigDecimal YIELD_STEP = new BigDecimal("0.0001");
    private static final BigDecimal YIELD_TOLERANCE = new BigDecimal("1e-9");
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;

    @Test
    void seededRandomBondsPreservePricingCashFlowAndAccrualInvariants() {
        Random random = new Random(SEED);
        PricingKernelSupport support = support();
        ReferenceKernel referenceKernel = new ReferenceKernel(support);
        YieldSolver yieldSolver = new YieldSolver(new OptimizedKernel(support), referenceKernel);
        CouponPeriodCounter periodCounter = new CouponPeriodCounter(new DayCountRegistry());
        CouponScheduleGenerator scheduleGenerator = new CouponScheduleGenerator(
                new EngineConfig(ExecutionMode.BATCH, 2));
        CashFlowGenerator cashFlowGenerator = new CashFlowGenerator(new DayCountRegistry());
        AccruedInterestCalculator accruedCalculator = new AccruedInterestCalculator(
                periodCounter, new DayCountRegistry());
        RiskCalculator riskCalculator = new RiskCalculator(support);
        BigDecimalMath decimalMath = new BigDecimalMath();
        double maximumYieldDifference = 0.0;
        int zeroCouponCases = 0;

        for (int index = 0; index < CASES; index++) {
            Bond bond = randomBond(random, index);
            CouponSchedule schedule = scheduleGenerator.generate(
                    bond, BusinessCalendar.of(bond.calendarId(), Set.of()));
            LocalDate settlement = randomSettlement(random, schedule, index);
            BigDecimal yield = BigDecimal.valueOf(random.nextDouble() * 0.2)
                    .setScale(8, RoundingMode.HALF_EVEN);
            PricingRequest request = new PricingRequest(
                    bond, settlement, yield, null, KernelType.REFERENCE);
            PricingKernelSupport.PreparedPricing prepared = support.prepare(request);
            PricingResult result = referenceKernel.price(request);

            assertEquals(PricingStatus.SUCCESS, result.status(),
                    "pricing failed for seeded case " + index + ": " + result.errorCode());
            assertNull(result.errorCode());

            CouponPeriodCounts counts = periodCounter.count(bond, schedule, settlement);
            BigDecimal expectedAccrued = expectedFixedAccrued(bond, counts);
            assertEquals(0, expectedAccrued.compareTo(prepared.accruedInterest()),
                    "A/E accrued calculation differed for case " + index);
            assertEquals(0, expectedAccrued.compareTo(
                            accruedCalculator.calculate(bond, schedule, settlement)),
                    "public accrued calculation differed for case " + index);
            assertTrue(expectedAccrued.signum() >= 0,
                    "negative accrued interest for case " + index);

            BigDecimal dirtyRaw = unroundedDirty(prepared, decimalMath);
            BigDecimal accruedRaw = expectedAccrued;
            BigDecimal cleanRaw = dirtyRaw.subtract(accruedRaw);
            assertEquals(0, dirtyRaw.compareTo(cleanRaw.add(accruedRaw)),
                    "unrounded accounting identity failed for case " + index);
            assertPublishedValue(dirtyRaw, result.dirtyPricePer100(), index, "dirty");
            assertPublishedValue(accruedRaw, result.accruedPer100(), index, "accrued");
            assertPublishedValue(cleanRaw, result.cleanPricePer100(), index, "clean");

            PricingResult higherYieldResult = referenceKernel.price(new PricingRequest(
                    bond, settlement, yield.add(YIELD_STEP), null, KernelType.REFERENCE));
            assertEquals(PricingStatus.SUCCESS, higherYieldResult.status(),
                    "higher-yield pricing failed for seeded case " + index);
            assertTrue(result.cleanPricePer100().compareTo(higherYieldResult.cleanPricePer100()) > 0,
                    "price did not strictly decrease with yield for seeded case " + index);

            YieldResult solved = yieldSolver.solve(new PricingRequest(
                    bond, settlement, null, result.cleanPricePer100(), KernelType.OPTIMIZED));
            assertEquals(YieldSolveStatus.SUCCESS, solved.status(),
                    "yield solve failed for seeded case " + index + ": " + solved.status());
            BigDecimal yieldDifference = solved.yield().subtract(yield).abs();
            maximumYieldDifference = StrictMath.max(
                    maximumYieldDifference, yieldDifference.doubleValue());
            assertTrue(yieldDifference.compareTo(YIELD_TOLERANCE) < 0,
                    "yield round-trip difference " + yieldDifference + " for case " + index);

            assertCashFlows(bond, schedule, cashFlowGenerator, index);
            boolean couponDate = schedule.periods().stream().anyMatch(period ->
                    period.accrualStart().equals(settlement)
                            || period.accrualEnd().equals(settlement));
            if (couponDate) {
                assertEquals(0, expectedAccrued.compareTo(BigDecimal.ZERO),
                        "accrued interest was nonzero on coupon date for case " + index);
            }

            if (bond.couponFrequency() == 0) {
                zeroCouponCases++;
                BigDecimal expectedDuration = zeroCouponDurationInYears(
                        schedule, prepared, settlement);
                var risk = riskCalculator.calculate(request);
                BigDecimal durationDifference = expectedDuration
                        .subtract(risk.macaulayDurationYears()).abs();
                assertTrue(durationDifference.compareTo(new BigDecimal("1e-32")) <= 0,
                        "zero-coupon duration differed for case " + index
                                + ": expected=" + expectedDuration
                                + ", actual=" + risk.macaulayDurationYears()
                                + ", settlement=" + settlement
                                + ", maturity=" + bond.maturityDate()
                                + ", basis=" + bond.dayCount()
                                + ", frequency=" + schedule.effectivePeriodFrequency()
                                + ", w=" + prepared.fractionalExponent()
                                + ", periods=" + schedule.periods().size());
            }
        }

        assertTrue(zeroCouponCases > 0);
        System.out.printf(
                "Prompt 11 invariants: cases=%d seed=%d zeroCouponCases=%d "
                        + "maxYieldDifference=%.12g failures=0%n",
                CASES, SEED, zeroCouponCases, maximumYieldDifference);
    }

    private static Bond randomBond(Random random, int index) {
        boolean zeroCoupon = index % 17 == 0;
        int[] frequencies = {1, 2, 4};
        int frequency = zeroCoupon ? 0 : frequencies[random.nextInt(frequencies.length)];
        boolean endOfMonth = index % 2 == 0;
        LocalDate issueDate = endOfMonth
                ? LocalDate.of(2024, 1, 31)
                : LocalDate.of(2024, 1, 15);
        int years = 2 + random.nextInt(29);
        LocalDate maturityDate = issueDate.plusMonths((long) years * 12);
        BigDecimal couponRate = zeroCoupon
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(0.005 + random.nextDouble() * 0.145)
                        .setScale(8, RoundingMode.HALF_EVEN);
        DayCountBasis[] dayCounts = DayCountBasis.values();

        return new Bond(
                "P11-" + index,
                "USD",
                new BigDecimal("100"),
                couponRate,
                frequency,
                issueDate,
                null,
                maturityDate,
                dayCounts[random.nextInt(dayCounts.length)],
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "P11-RANDOM",
                endOfMonth,
                new BigDecimal("100"));
    }

    private static LocalDate randomSettlement(Random random, CouponSchedule schedule, int index) {
        if (index % 4 == 0) {
            return schedule.periods().get(
                    random.nextInt(schedule.periods().size())).accrualStart();
        }
        var period = schedule.periods().get(random.nextInt(schedule.periods().size()));
        long daysInPeriod = ChronoUnit.DAYS.between(period.accrualStart(), period.accrualEnd());
        return period.accrualStart().plusDays(random.nextInt((int) daysInPeriod));
    }

    private static BigDecimal expectedFixedAccrued(Bond bond, CouponPeriodCounts counts) {
        if (bond.couponFrequency() == 0 || counts.aDays().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal couponPerPeriod = new BigDecimal("100").multiply(bond.couponRate())
                .divide(BigDecimal.valueOf(counts.effectivePeriodFrequency()), MATH_CONTEXT);
        return couponPerPeriod.multiply(counts.aDays())
                .divide(counts.eDays(), MATH_CONTEXT);
    }

    private static BigDecimal unroundedDirty(
            PricingKernelSupport.PreparedPricing input, BigDecimalMath decimalMath) {
        BigDecimal logarithm = decimalMath.ln(input.discountBase()).value();
        BigDecimal fractionalPower = decimalMath.exp(
                input.fractionalExponent().multiply(logarithm, MATH_CONTEXT)).value();
        BigDecimal dirty = BigDecimal.ZERO;
        for (int index = 0; index < input.periodAmounts().length; index++) {
            BigDecimal denominator = input.discountBase().pow(index, MATH_CONTEXT)
                    .multiply(fractionalPower, MATH_CONTEXT);
            dirty = dirty.add(
                    input.periodAmounts()[index].divide(denominator, MATH_CONTEXT),
                    MATH_CONTEXT);
        }
        return dirty;
    }

    private static void assertCashFlows(
            Bond bond,
            CouponSchedule schedule,
            CashFlowGenerator generator,
            int caseIndex) {
        var flows = generator.generate(bond, schedule);
        assertEquals(schedule.periods().size(), flows.size(),
                "cash-flow count differed from schedule for case " + caseIndex);
        assertEquals(1, flows.stream()
                .filter(flow -> flow.principalAmount().signum() > 0).count(),
                "principal was not redeemed exactly once for case " + caseIndex);

        BigDecimal expectedCoupon = bond.couponFrequency() == 0
                ? BigDecimal.ZERO
                : new BigDecimal("100").multiply(bond.couponRate())
                        .divide(BigDecimal.valueOf(bond.couponFrequency()), MATH_CONTEXT);
        for (int index = 0; index < flows.size(); index++) {
            CashFlow flow = flows.get(index);
            assertTrue(!flow.unadjustedDate().isAfter(bond.maturityDate()),
                    "cash flow occurred after maturity for case " + caseIndex);
            assertEquals(0, flow.couponAmount().compareTo(expectedCoupon),
                    "fixed coupon differed for case " + caseIndex + ", flow " + index);
            if (index > 0) {
                assertTrue(flow.unadjustedDate().isAfter(flows.get(index - 1).unadjustedDate()),
                        "cash-flow dates were not strictly increasing for case " + caseIndex);
            }
        }

        CashFlow finalFlow = flows.get(flows.size() - 1);
        assertEquals(bond.maturityDate(), finalFlow.unadjustedDate());
        assertEquals(0, finalFlow.principalAmount().compareTo(bond.redemptionPer100()));
        assertTrue(flows.subList(0, flows.size() - 1).stream()
                .allMatch(flow -> flow.principalAmount().signum() == 0),
                "principal was paid before the final flow for case " + caseIndex);
    }

    private static BigDecimal zeroCouponDurationInYears(
            CouponSchedule schedule,
            PricingKernelSupport.PreparedPricing prepared,
            LocalDate settlement) {
        int containingPeriod = -1;
        for (int index = 0; index < schedule.periods().size(); index++) {
            var period = schedule.periods().get(index);
            if (!settlement.isBefore(period.accrualStart())
                    && settlement.isBefore(period.accrualEnd())) {
                containingPeriod = index;
                break;
            }
        }
        if (containingPeriod < 0) {
            throw new AssertionError("No period contains settlement " + settlement);
        }
        BigDecimal periodsToMaturity = BigDecimal.valueOf(
                        schedule.periods().size() - containingPeriod - 1)
                .add(prepared.fractionalExponent(), MATH_CONTEXT);
        return periodsToMaturity.divide(
                BigDecimal.valueOf(schedule.effectivePeriodFrequency()), MATH_CONTEXT);
    }

    private static void assertPublishedValue(
            BigDecimal raw, BigDecimal published, int caseIndex, String field) {
        BigDecimal independentlyRounded = raw.setScale(10, RoundingMode.HALF_EVEN);
        assertEquals(10, published.scale(), field + " scale differed for case " + caseIndex);
        assertEquals(independentlyRounded, published,
                field + " output rounding differed for case " + caseIndex);
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }
}
