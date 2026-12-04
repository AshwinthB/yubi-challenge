package com.yubi.bondengine.unit;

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
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.io.BondCsvParser;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.risk.OptimizedRiskCalculator;
import com.yubi.bondengine.risk.OptimizedRiskMeasures;
import com.yubi.bondengine.risk.RiskCalculator;
import com.yubi.bondengine.risk.RiskMeasures;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiskAnalyticsTest {
    @Test
    void zeroCouponMacaulayDurationIsExactlyFiveYears() {
        Bond zeroCoupon = bond(
                "ZERO-DURATION",
                BigDecimal.ZERO,
                0,
                LocalDate.of(2021, 3, 15),
                LocalDate.of(2031, 3, 15));
        PricingRequest request = request(
                zeroCoupon, LocalDate.of(2026, 3, 15), new BigDecimal("0.04"));
        PricingKernelSupport support = support();

        RiskMeasures reference = new RiskCalculator(support).calculate(request);
        OptimizedRiskMeasures optimized = new OptimizedRiskCalculator(support).calculate(request);

        assertEquals(0, reference.macaulayDurationYears()
                .compareTo(new BigDecimal("5.0")),
                "reference duration was " + reference.macaulayDurationYears());
        assertEquals(5.0, optimized.macaulayDurationYears(), 0.0);
    }

    @Test
    void riskMeasuresHaveExpectedOrderingAndPositiveDv01() {
        LocalDate issue = LocalDate.of(2025, 3, 15);
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        BigDecimal yield = new BigDecimal("0.08");
        RiskCalculator calculator = new RiskCalculator(support());

        RiskMeasures lowCoupon = calculator.calculate(request(
                bond("LOW-COUPON", new BigDecimal("0.04"), 2,
                        issue, LocalDate.of(2030, 3, 15)),
                settlement, yield));
        RiskMeasures highCoupon = calculator.calculate(request(
                bond("HIGH-COUPON", new BigDecimal("0.12"), 2,
                        issue, LocalDate.of(2030, 3, 15)),
                settlement, yield));
        RiskMeasures shorterParBond = calculator.calculate(request(
                bond("SHORT-PAR", new BigDecimal("0.08"), 2,
                        issue, LocalDate.of(2030, 3, 15)),
                settlement, yield));
        RiskMeasures longerParBond = calculator.calculate(request(
                bond("LONG-PAR", new BigDecimal("0.08"), 2,
                        issue, LocalDate.of(2040, 3, 15)),
                settlement, yield));

        assertTrue(highCoupon.macaulayDurationYears()
                .compareTo(lowCoupon.macaulayDurationYears()) < 0);
        assertTrue(longerParBond.macaulayDurationYears()
                .compareTo(shorterParBond.macaulayDurationYears()) > 0);
        assertTrue(lowCoupon.dv01Per100().signum() > 0);
        assertTrue(lowCoupon.convexityYearsSquared().signum() > 0);
    }

    @Test
    void referenceAndOptimizedRiskCalculationsAgree() {
        Bond bond = bond(
                "RISK-PARITY",
                new BigDecimal("0.065"),
                4,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2035, 1, 15));
        PricingRequest request = request(
                bond, LocalDate.of(2027, 4, 25), new BigDecimal("0.071"));
        PricingKernelSupport support = support();
        RiskMeasures reference = new RiskCalculator(support).calculate(request);
        OptimizedRiskMeasures optimized = new OptimizedRiskCalculator(support).calculate(request);

        assertEquals(reference.macaulayDurationYears().doubleValue(),
                optimized.macaulayDurationYears(), 1e-11);
        assertEquals(reference.modifiedDurationYears().doubleValue(),
                optimized.modifiedDurationYears(), 1e-11);
        assertEquals(reference.convexityYearsSquared().doubleValue(),
                optimized.convexityYearsSquared(), 1e-10);
        assertEquals(reference.dv01Per100().doubleValue(),
                optimized.dv01Per100(), 1e-11);
    }

    @Test
    void thirtyE360NegativeDscCasesReturnPositiveDv01Magnitudes() throws Exception {
        List<BondCsvRecord> cases;
        try (Reader reader = Files.newBufferedReader(
                Path.of("data", "validation", "heavy",
                        "remaining_risk_failure_intermediates.csv"))) {
            cases = new BondCsvParser(KernelType.REFERENCE).parse(reader);
        }
        Set<String> expectedBondIds = Set.of(
                "BOND-009691", "BOND-010409", "BOND-016745", "BOND-020321",
                "BOND-036379", "BOND-036593", "BOND-057377", "BOND-065156",
                "BOND-079244", "BOND-080252", "BOND-084281");
        PricingKernelSupport support = support();
        RiskCalculator referenceCalculator = new RiskCalculator(support);
        OptimizedRiskCalculator optimizedCalculator = new OptimizedRiskCalculator(support);
        int checked = 0;

        for (BondCsvRecord bondRecord : cases) {
            String bondId = bondRecord.bond().bondId();
            if (!expectedBondIds.contains(bondId)) {
                continue;
            }
            assertTrue(bondRecord.valid(), bondId + " must remain valid");
            PricingRequest request = bondRecord.pricingRequest();
            assertTrue(support.prepare(request).fractionalExponent().signum() < 0,
                    bondId + " must retain its convention-derived negative DSC");
            RiskMeasures reference = referenceCalculator.calculate(request);
            OptimizedRiskMeasures optimized = optimizedCalculator.calculate(
                    new PricingRequest(request.bond(), request.settlementDate(),
                            request.yield(), null, KernelType.OPTIMIZED));

            assertTrue(reference.modifiedDurationYears().signum() < 0,
                    bondId + " must retain its negative signed duration");
            assertTrue(optimized.modifiedDurationYears() < 0.0,
                    bondId + " OptimizedKernel must retain its negative signed duration");
            assertTrue(reference.dv01Per100().signum() > 0,
                    bondId + " ReferenceKernel DV01 must be a positive magnitude");
            assertTrue(optimized.dv01Per100() > 0.0,
                    bondId + " OptimizedKernel DV01 must be a positive magnitude");
            assertEquals(reference.dv01Per100().doubleValue(),
                    optimized.dv01Per100(), 1e-11, bondId + " DV01 parity");
            checked++;
        }

        assertEquals(expectedBondIds.size(), checked);
    }

    private static Bond bond(
            String id, BigDecimal coupon, int frequency, LocalDate issue, LocalDate maturity) {
        return new Bond(
                id,
                "USD",
                new BigDecimal("100"),
                coupon,
                frequency,
                issue,
                null,
                maturity,
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "TEST",
                false,
                new BigDecimal("100"));
    }

    private static PricingRequest request(Bond bond, LocalDate settlement, BigDecimal yield) {
        return new PricingRequest(bond, settlement, yield, null, KernelType.REFERENCE);
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }
}
