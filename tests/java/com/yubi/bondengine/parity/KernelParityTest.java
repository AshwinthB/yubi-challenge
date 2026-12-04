package com.yubi.bondengine.parity;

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
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KernelParityTest {
    private static final int CASES = 5_000;
    private static final long SEED = 20261204L;
    private static final double MAXIMUM_DIFFERENCE = 1e-8;

    @Test
    void referenceAndOptimizedKernelsAgreeOnFiveThousandRandomBonds() {
        Random random = new Random(SEED);
        DayCountRegistry registry = new DayCountRegistry();
        PricingKernelSupport support = new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                registry,
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        ReferenceKernel referenceKernel = new ReferenceKernel(support);
        OptimizedKernel optimizedKernel = new OptimizedKernel(support);
        DayCountBasis[] bases = DayCountBasis.values();
        int[] frequencies = {1, 2, 4};
        EnumSet<DayCountBasis> seenBases = EnumSet.noneOf(DayCountBasis.class);
        Set<Integer> seenFrequencies = new java.util.HashSet<>();
        double maximumAbsoluteDifference = 0.0;
        double maximumRelativeDifference = 0.0;
        int failures = 0;

        for (int index = 0; index < CASES; index++) {
            int frequency = frequencies[index % frequencies.length];
            DayCountBasis basis = index < bases.length
                    ? bases[index]
                    : bases[random.nextInt(bases.length)];
            int years = 1 + random.nextInt(30);
            int month = 1 + random.nextInt(12);
            int day = 1 + random.nextInt(28);
            LocalDate maturity = LocalDate.of(2060, month, day);
            LocalDate issue = maturity.minusYears(years);
            int periodIndex = random.nextInt(years * frequency);
            LocalDate periodStart = issue.plusMonths((long) periodIndex * (12 / frequency));
            LocalDate settlement = periodStart.plusDays(random.nextInt(30));
            BigDecimal couponRate = BigDecimal.valueOf(random.nextDouble() * 0.15);
            BigDecimal yield = BigDecimal.valueOf(-0.05 + random.nextDouble() * 0.35);
            CouponAmountPolicy policy = random.nextBoolean()
                    ? CouponAmountPolicy.FIXED_PER_PERIOD
                    : CouponAmountPolicy.ACCRUAL_BASED;
            Bond bond = new Bond(
                    "PARITY-" + index,
                    "USD",
                    new BigDecimal("100"),
                    couponRate,
                    frequency,
                    issue,
                    null,
                    maturity,
                    basis,
                    policy,
                    YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                    BusinessDayConvention.UNADJUSTED,
                    "PARITY",
                    false,
                    new BigDecimal("100"));
            PricingResult reference = referenceKernel.price(new PricingRequest(
                    bond, settlement, yield, null, KernelType.REFERENCE));
            PricingResult optimized = optimizedKernel.price(new PricingRequest(
                    bond, settlement, yield, null, KernelType.OPTIMIZED));
            seenBases.add(basis);
            seenFrequencies.add(frequency);

            if (reference.status() != PricingStatus.SUCCESS
                    || optimized.status() != PricingStatus.SUCCESS) {
                failures++;
                continue;
            }

            double cleanDifference = StrictMath.abs(
                    reference.cleanPricePer100().doubleValue()
                            - optimized.cleanPricePer100().doubleValue());
            double dirtyDifference = StrictMath.abs(
                    reference.dirtyPricePer100().doubleValue()
                            - optimized.dirtyPricePer100().doubleValue());
            double cleanRelative = cleanDifference
                    / StrictMath.abs(reference.cleanPricePer100().doubleValue());
            double dirtyRelative = dirtyDifference
                    / StrictMath.abs(reference.dirtyPricePer100().doubleValue());
            maximumAbsoluteDifference = StrictMath.max(
                    maximumAbsoluteDifference, StrictMath.max(cleanDifference, dirtyDifference));
            maximumRelativeDifference = StrictMath.max(
                    maximumRelativeDifference, StrictMath.max(cleanRelative, dirtyRelative));
            if (cleanDifference > MAXIMUM_DIFFERENCE
                    || dirtyDifference > MAXIMUM_DIFFERENCE) {
                failures++;
            }
        }

        System.out.printf(
                "Kernel parity: cases=%d seed=%d maximumAbsoluteDifference=%.12g "
                        + "maximumRelativeDifference=%.12g failures=%d%n",
                CASES, SEED, maximumAbsoluteDifference, maximumRelativeDifference, failures);
        assertEquals(bases.length, seenBases.size(), "all six day counts must be covered");
        assertEquals(frequencies.length, seenFrequencies.size(), "frequencies 1, 2, and 4 must be covered");
        assertTrue(failures == 0, "kernel parity failures: " + failures);
    }
}
