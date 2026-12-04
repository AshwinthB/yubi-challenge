package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolveStatus;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YieldSolverTest {
    @Test
    void nonPositiveTargetPriceReturnsInvalidPriceWithoutYield() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        YieldSolver solver = solver();

        for (BigDecimal invalidPrice : new BigDecimal[] {
                BigDecimal.ZERO, new BigDecimal("-0.01")}) {
            YieldResult result = solver.solve(new PricingRequest(
                    bond,
                    LocalDate.of(2026, 3, 15),
                    null,
                    invalidPrice,
                    KernelType.OPTIMIZED));

            assertEquals(YieldSolveStatus.INVALID_PRICE, result.status());
            assertNull(result.yield());
        }
    }

    @Test
    void targetOutsideBothBracketsReturnsNoBracketWithoutYield() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        YieldResult result = solver().solve(new PricingRequest(
                bond,
                LocalDate.of(2026, 3, 15),
                null,
                new BigDecimal("10000"),
                KernelType.OPTIMIZED));

        assertEquals(YieldSolveStatus.NO_BRACKET, result.status());
        assertNull(result.yield());
    }

    @Test
    void solvedYieldIsVerifiedByReferenceKernel() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        PricingKernelSupport support = support();
        BigDecimal knownYield = new BigDecimal("0.073");
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        PricingResult priced = new ReferenceKernel(support).price(
                new PricingRequest(bond, settlement, knownYield, null, KernelType.REFERENCE));

        YieldResult solved = new YieldSolver(
                new OptimizedKernel(support), new ReferenceKernel(support))
                .solve(new PricingRequest(
                        bond,
                        settlement,
                        null,
                        priced.cleanPricePer100(),
                        KernelType.OPTIMIZED));

        assertEquals(YieldSolveStatus.SUCCESS, solved.status());
        assertTrue(solved.yield().subtract(knownYield).abs()
                .compareTo(new BigDecimal("1e-9")) < 0);
        assertTrue(solved.referenceResidual().abs()
                .compareTo(new BigDecimal("1e-8")) <= 0);
    }

    @Test
    void widensBracketWhenYieldIsOutsideInitialInterval() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        PricingKernelSupport support = support();
        BigDecimal knownYield = new BigDecimal("0.8");
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        PricingResult priced = new ReferenceKernel(support).price(
                new PricingRequest(bond, settlement, knownYield, null, KernelType.REFERENCE));

        YieldResult solved = new YieldSolver(
                new OptimizedKernel(support), new ReferenceKernel(support))
                .solve(new PricingRequest(
                        bond,
                        settlement,
                        null,
                        priced.cleanPricePer100(),
                        KernelType.OPTIMIZED));

        assertEquals(YieldSolveStatus.SUCCESS, solved.status());
        assertTrue(solved.yield().subtract(knownYield).abs()
                .compareTo(new BigDecimal("1e-9")) < 0);
    }

    private static YieldSolver solver() {
        PricingKernelSupport support = support();
        return new YieldSolver(new OptimizedKernel(support), new ReferenceKernel(support));
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }
}
