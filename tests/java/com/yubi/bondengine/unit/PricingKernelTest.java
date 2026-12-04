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
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingKernelTest {
    @Test
    void parYieldOnCouponDateProducesExactlyOneHundredClean() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        BigDecimal yield = new BigDecimal("0.08");
        PricingKernelSupport support = support();

        PricingResult reference = new ReferenceKernel(support)
                .price(request(bond, settlement, yield, KernelType.REFERENCE));
        PricingResult optimized = new OptimizedKernel(support)
                .price(request(bond, settlement, yield, KernelType.OPTIMIZED));

        assertEquals(PricingStatus.SUCCESS, reference.status());
        assertEquals(new BigDecimal("100.0000000000"), reference.cleanPricePer100());
        assertEquals(PricingStatus.SUCCESS, optimized.status());
        assertEquals(new BigDecimal("100.0000000000"), optimized.cleanPricePer100());
    }

    @Test
    void bothKernelsPreserveDirtyEqualsCleanPlusAccrued() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        LocalDate settlement = LocalDate.of(2026, 6, 15);
        PricingKernelSupport support = support();

        PricingResult reference = new ReferenceKernel(support).price(
                request(bond, settlement, new BigDecimal("0.075"), KernelType.REFERENCE));
        PricingResult optimized = new OptimizedKernel(support).price(
                request(bond, settlement, new BigDecimal("0.075"), KernelType.OPTIMIZED));

        assertEquals(0, reference.dirtyPricePer100()
                .compareTo(reference.cleanPricePer100().add(reference.accruedPer100())));
        assertEquals(0, optimized.dirtyPricePer100()
                .compareTo(optimized.cleanPricePer100().add(optimized.accruedPer100())));
    }

    @Test
    void cleanPriceUsesUnroundedDirtyAndAccruedValues() {
        PricingResult result = support().success(
                "ROUNDING-TEST",
                new BigDecimal("0.05"),
                new BigDecimal("100.00000000006"),
                new BigDecimal("2.00000000004"));

        assertEquals(new BigDecimal("100.0000000001"), result.dirtyPricePer100());
        assertEquals(new BigDecimal("2.0000000000"), result.accruedPer100());
        assertEquals(new BigDecimal("98.0000000000"), result.cleanPricePer100());
    }

    @Test
    void referencePriceStrictlyDecreasesAcrossFiftyIncreasingYields() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        LocalDate settlement = LocalDate.of(2026, 6, 15);
        ReferenceKernel kernel = new ReferenceKernel(support());
        BigDecimal previousPrice = null;

        for (int index = 0; index < 50; index++) {
            BigDecimal yield = BigDecimal.valueOf(-0.05 + 0.35 * index / 49.0);
            PricingResult result = kernel.price(
                    request(bond, settlement, yield, KernelType.REFERENCE));
            assertEquals(PricingStatus.SUCCESS, result.status());
            if (previousPrice != null) {
                assertTrue(result.cleanPricePer100().compareTo(previousPrice) < 0,
                        "price did not decrease at yield " + yield);
            }
            previousPrice = result.cleanPricePer100();
        }
    }

    @Test
    void zeroCouponHasZeroAccruedInterestInBothKernels() {
        Bond bond = Prompt4TestFixtures.bond(
                "ZERO-PRICE-TEST",
                0,
                BigDecimal.ZERO,
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                com.yubi.bondengine.domain.BusinessDayConvention.UNADJUSTED,
                "TEST");
        LocalDate settlement = LocalDate.of(2026, 6, 15);
        PricingKernelSupport support = support();

        PricingResult reference = new ReferenceKernel(support).price(
                request(bond, settlement, new BigDecimal("0.07"), KernelType.REFERENCE));
        PricingResult optimized = new OptimizedKernel(support).price(
                request(bond, settlement, new BigDecimal("0.07"), KernelType.OPTIMIZED));

        assertEquals(BigDecimal.ZERO.setScale(10), reference.accruedPer100());
        assertEquals(BigDecimal.ZERO.setScale(10), optimized.accruedPer100());
    }

    @Test
    void outOfRangeYieldReturnsAnExplicitFailureResult() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        PricingResult result = new ReferenceKernel(support()).price(
                request(bond, LocalDate.of(2026, 6, 15),
                        new BigDecimal("1.01"), KernelType.REFERENCE));

        assertEquals(PricingStatus.FAILED, result.status());
        assertEquals("YIELD_OUT_OF_RANGE", result.errorCode());
        assertTrue(result.cleanPricePer100() == null);
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }

    private static PricingRequest request(
            Bond bond, LocalDate settlement, BigDecimal yield, KernelType kernel) {
        return new PricingRequest(bond, settlement, yield, null, kernel);
    }
}
