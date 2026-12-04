package com.yubi.bondengine.integration;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.risk.RiskCalculator;
import com.yubi.bondengine.risk.RiskMeasures;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolveStatus;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Prompt6AnalyticsVerificationTest {
    private static final long RANDOM_SEED = 20261204L;
    private static final int ROUND_TRIP_CASES = 1_000;
    private static final int FINITE_DIFFERENCE_CASES = 500;

    @Test
    void solvesOneThousandRandomYieldRoundTrips() {
        Random random = new Random(RANDOM_SEED);
        PricingKernelSupport support = support();
        ReferenceKernel referenceKernel = new ReferenceKernel(support);
        OptimizedKernel optimizedKernel = new OptimizedKernel(support);
        YieldSolver solver = new YieldSolver(optimizedKernel, referenceKernel);
        double maximumAbsoluteYieldDifference = 0.0;

        for (int index = 0; index < ROUND_TRIP_CASES; index++) {
            RandomBond randomBond = randomBond(random, index);
            BigDecimal yield = BigDecimal.valueOf(-0.05 + random.nextDouble() * 0.35);
            PricingResult initialPrice = referenceKernel.price(
                    request(randomBond, yield, KernelType.REFERENCE));
            assertEquals(PricingStatus.SUCCESS, initialPrice.status(),
                    "reference price failed for round-trip case " + index);

            YieldResult solved = solver.solve(new PricingRequest(
                    randomBond.bond(),
                    randomBond.settlement(),
                    null,
                    initialPrice.cleanPricePer100(),
                    KernelType.OPTIMIZED));
            assertEquals(YieldSolveStatus.SUCCESS, solved.status(),
                    "yield solve failed for case " + index + ": " + solved.status());
            double difference = StrictMath.abs(solved.yield().doubleValue() - yield.doubleValue());
            maximumAbsoluteYieldDifference = StrictMath.max(maximumAbsoluteYieldDifference, difference);
            if (difference >= 1e-9) {
                throw new AssertionError(
                        "round-trip yield difference " + difference + " for case " + index);
            }
        }

        System.out.printf(
                "Yield round-trip: cases=%d seed=%d maximumAbsoluteYieldDifference=%.12g failures=0%n",
                ROUND_TRIP_CASES, RANDOM_SEED, maximumAbsoluteYieldDifference);
    }

    @Test
    void verifiesRiskAgainstFiniteDifferencesForFiveHundredRandomBonds() {
        Random random = new Random(RANDOM_SEED);
        PricingKernelSupport support = support();
        RiskCalculator riskCalculator = new RiskCalculator(support);
        double maximumModifiedRelativeDifference = 0.0;
        double maximumConvexityRelativeDifference = 0.0;
        int failures = 0;
        String firstFailure = null;

        for (int index = 0; index < FINITE_DIFFERENCE_CASES; index++) {
            RandomBond randomBond = randomBond(random, index + 10_000);
            BigDecimal yield = BigDecimal.valueOf(-0.05 + random.nextDouble() * 0.35);
            RiskMeasures risk = riskCalculator.calculate(
                    request(randomBond, yield, KernelType.REFERENCE));

            double centerPrice = unroundedDirtyPrice(support, randomBond, yield);
            double modifiedStep = 1e-5;
            double modifiedPlus = unroundedDirtyPrice(
                    support, randomBond, yield.add(BigDecimal.valueOf(modifiedStep)));
            double modifiedMinus = unroundedDirtyPrice(
                    support, randomBond, yield.subtract(BigDecimal.valueOf(modifiedStep)));
            double finiteDifferenceModified = -(modifiedPlus - modifiedMinus)
                    / (2.0 * modifiedStep * centerPrice);
            double modifiedRelativeDifference = relativeDifference(
                    risk.modifiedDurationYears().doubleValue(), finiteDifferenceModified);
            maximumModifiedRelativeDifference = StrictMath.max(
                    maximumModifiedRelativeDifference, modifiedRelativeDifference);

            double convexityStep = 1e-4;
            double convexityPlus = unroundedDirtyPrice(
                    support, randomBond, yield.add(BigDecimal.valueOf(convexityStep)));
            double convexityMinus = unroundedDirtyPrice(
                    support, randomBond, yield.subtract(BigDecimal.valueOf(convexityStep)));
            double finiteDifferenceConvexity = (convexityPlus + convexityMinus - 2.0 * centerPrice)
                    / (convexityStep * convexityStep * centerPrice);
            double convexityRelativeDifference = relativeDifference(
                    risk.convexityYearsSquared().doubleValue(), finiteDifferenceConvexity);
            maximumConvexityRelativeDifference = StrictMath.max(
                    maximumConvexityRelativeDifference, convexityRelativeDifference);

            if (modifiedRelativeDifference >= 1e-6
                    || convexityRelativeDifference >= 1e-4) {
                failures++;
                if (firstFailure == null) {
                    firstFailure = "case " + index + " modifiedRelative="
                            + modifiedRelativeDifference + " convexityRelative="
                            + convexityRelativeDifference;
                }
            }
        }

        System.out.printf(
                "Finite-difference risk: cases=%d seed=%d maxModifiedRelativeDifference=%.12g "
                        + "maxConvexityRelativeDifference=%.12g failures=%d%n",
                FINITE_DIFFERENCE_CASES,
                RANDOM_SEED,
                maximumModifiedRelativeDifference,
                maximumConvexityRelativeDifference,
                failures);
        if (failures != 0) {
            throw new AssertionError(firstFailure);
        }
    }

    private static RandomBond randomBond(Random random, int caseIndex) {
        boolean zeroCoupon = caseIndex % 19 == 0;
        int[] couponFrequencies = {1, 2, 4};
        int couponFrequency = zeroCoupon
                ? 0
                : couponFrequencies[random.nextInt(couponFrequencies.length)];
        int effectiveFrequency = zeroCoupon ? 2 : couponFrequency;
        int years = 1 + random.nextInt(30);
        boolean endOfMonth = caseIndex % 2 == 0;
        LocalDate issueDate = endOfMonth
                ? LocalDate.of(2026, 1, 31)
                : LocalDate.of(2026, 1, 15);
        LocalDate maturityDate = issueDate.plusMonths((long) years * 12);
        int periodCount = years * effectiveFrequency;
        int settlementPeriod = random.nextInt(periodCount);
        int monthsPerPeriod = 12 / effectiveFrequency;
        LocalDate settlement = issueDate
                .plusMonths((long) settlementPeriod * monthsPerPeriod)
                .plusDays(10);
        BigDecimal couponRate = zeroCoupon
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(0.01 + random.nextDouble() * 0.14);
        DayCountBasis[] bases = DayCountBasis.values();
        DayCountBasis basis = bases[random.nextInt(bases.length)];

        Bond bond = new Bond(
                "P6-RANDOM-" + caseIndex,
                "USD",
                new BigDecimal("100"),
                couponRate,
                couponFrequency,
                issueDate,
                null,
                maturityDate,
                basis,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "RANDOM",
                endOfMonth,
                new BigDecimal("100"));
        return new RandomBond(bond, settlement);
    }

    private static PricingRequest request(
            RandomBond randomBond, BigDecimal yield, KernelType kernelType) {
        return request(randomBond.bond(), randomBond.settlement(), yield, kernelType);
    }

    private static PricingRequest request(
            Bond bond, LocalDate settlement, BigDecimal yield, KernelType kernelType) {
        return new PricingRequest(bond, settlement, yield, null, kernelType);
    }

    private static double unroundedDirtyPrice(
            PricingKernelSupport support, RandomBond randomBond, BigDecimal yield) {
        PricingKernelSupport.PreparedPricing input = support.prepare(
                request(randomBond, yield, KernelType.REFERENCE));
        double x = input.discountBase().doubleValue();
        double discountFactor = StrictMath.pow(x, -input.fractionalExponent().doubleValue());
        double[] cashFlows = new double[input.periodAmounts().length];
        for (int index = 0; index < cashFlows.length; index++) {
            cashFlows[index] = input.periodAmounts()[index].doubleValue();
        }
        double dirtyPrice = 0.0;
        for (double cashFlow : cashFlows) {
            dirtyPrice += cashFlow * discountFactor;
            discountFactor /= x;
        }
        return dirtyPrice;
    }

    private static double relativeDifference(double calculated, double finiteDifference) {
        return StrictMath.abs(calculated - finiteDifference) / StrictMath.abs(finiteDifference);
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }

    private record RandomBond(Bond bond, LocalDate settlement) {
    }
}
