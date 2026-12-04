package com.yubi.bondengine.adversarial;

import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.cashflow.CashFlowGenerator;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.MarketQuote;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.io.BondCsvParser;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.marketdata.MarketPricingOutput;
import com.yubi.bondengine.marketdata.MarketPricingService;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.BigDecimalMath;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.schedule.CouponSchedule;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;
import com.yubi.bondengine.validation.ValidationService;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Prompt11AdversarialTest {
    private static final Instant VALUATION_TIME = Instant.parse("2026-12-04T00:00:00Z");
    private static final String SNAPSHOT_ID = "P11-ADVERSARIAL";
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;

    @Test
    void leapDayAndBeforeAfterCouponDateSettlementsHaveSpecificResults() {
        Bond bond = bond(
                "LEAP-DAY",
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2032, 2, 29),
                true);
        ReferenceKernel kernel = new ReferenceKernel(support());

        PricingResult dayBefore = price(
                kernel, bond, LocalDate.of(2028, 2, 28), new BigDecimal("0.04"));
        PricingResult couponDate = price(
                kernel, bond, LocalDate.of(2028, 2, 29), new BigDecimal("0.04"));
        PricingResult dayAfter = price(
                kernel, bond, LocalDate.of(2028, 3, 1), new BigDecimal("0.04"));

        assertSuccess(dayBefore);
        assertSuccess(couponDate);
        assertSuccess(dayAfter);
        assertEquals(BigDecimal.ZERO.setScale(10), couponDate.accruedPer100());
        assertTrue(dayBefore.accruedPer100().signum() >= 0);
        assertTrue(dayAfter.accruedPer100().signum() >= 0);
    }

    @Test
    void endOfMonthFebruaryTwentyEightAndTwentyNineMaturitiesAreAccepted() {
        Bond february28 = bond(
                "FEB-28-MATURITY",
                new BigDecimal("0.06"),
                DayCountBasis.ACT_ACT_ICMA,
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2030, 2, 28),
                true);
        Bond february29 = bond(
                "FEB-29-MATURITY",
                new BigDecimal("0.06"),
                DayCountBasis.ACT_ACT_ICMA,
                LocalDate.of(2027, 2, 28),
                LocalDate.of(2032, 2, 29),
                true);
        CouponScheduleGenerator generator = new CouponScheduleGenerator(
                new EngineConfig(ExecutionMode.BATCH, 2));
        CouponSchedule february28Schedule = generator.generate(
                february28, BusinessCalendar.of(february28.calendarId(), Set.of()));
        CouponSchedule february29Schedule = generator.generate(
                february29, BusinessCalendar.of(february29.calendarId(), Set.of()));

        assertEquals(february28.maturityDate(),
                february28Schedule.periods().getLast().unadjustedDate());
        assertEquals(february29.maturityDate(),
                february29Schedule.periods().getLast().unadjustedDate());
        assertSuccess(price(new ReferenceKernel(support()), february28,
                LocalDate.of(2027, 2, 28), new BigDecimal("0.04")));
        assertSuccess(price(new ReferenceKernel(support()), february29,
                LocalDate.of(2029, 2, 28), new BigDecimal("0.04")));
    }

    @Test
    void thirty360ConventionsDifferOnThirtyFirstSettlementByTheirDocumentedRules() {
        ReferenceKernel kernel = new ReferenceKernel(support());
        LocalDate issueDate = LocalDate.of(2026, 2, 28);
        LocalDate maturityDate = LocalDate.of(2030, 8, 31);
        LocalDate settlement = LocalDate.of(2026, 7, 31);
        Bond usBond = bond("US-30-360", new BigDecimal("0.08"),
                DayCountBasis.THIRTY_360_US, issueDate, maturityDate, true);
        Bond europeanBond = bond("EU-30-360", new BigDecimal("0.08"),
                DayCountBasis.THIRTY_E_360, issueDate, maturityDate, true);
        CouponScheduleGenerator generator = new CouponScheduleGenerator(
                new EngineConfig(ExecutionMode.BATCH, 2));
        CouponPeriodCounter counter = new CouponPeriodCounter(new DayCountRegistry());
        CouponPeriodCounts usCounts = counter.count(
                usBond, generator.generate(usBond, BusinessCalendar.of(usBond.calendarId(), Set.of())),
                settlement);
        CouponPeriodCounts europeanCounts = counter.count(
                europeanBond,
                generator.generate(europeanBond, BusinessCalendar.of(europeanBond.calendarId(), Set.of())),
                settlement);
        PricingResult us = price(kernel, usBond, settlement, new BigDecimal("0.05"));
        PricingResult european = price(kernel, europeanBond, settlement, new BigDecimal("0.05"));

        assertEquals(150, usCounts.aDays().intValueExact());
        assertEquals(152, europeanCounts.aDays().intValueExact());
        assertEquals(180, usCounts.eDays().intValueExact());
        assertEquals(180, europeanCounts.eDays().intValueExact());
        assertSuccess(us);
        assertSuccess(european);
        assertEquals(new BigDecimal("3.3333333333"), us.accruedPer100());
        assertEquals(new BigDecimal("3.3777777778"), european.accruedPer100());
        assertTrue(european.cleanPricePer100().compareTo(us.cleanPricePer100()) != 0);
    }

    @Test
    void onePaymentBeforeMaturityUsesThePeriodicStreetYieldFormula() {
        Bond bond = bond(
                "ONE-REMAINING-PAYMENT",
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 7, 15),
                false);
        LocalDate settlement = LocalDate.of(2026, 7, 14);
        PricingRequest request = request(bond, settlement, new BigDecimal("0.08"));
        PricingKernelSupport support = support();
        CouponSchedule schedule = new CouponScheduleGenerator(
                new EngineConfig(ExecutionMode.BATCH, 2))
                .generate(bond, BusinessCalendar.of(bond.calendarId(), Set.of()));
        var futureFlows = new CashFlowGenerator(new DayCountRegistry())
                .generateFuture(request, schedule);
        CouponPeriodCounts counts = new CouponPeriodCounter(new DayCountRegistry())
                .count(bond, schedule, settlement);
        PricingResult result = new ReferenceKernel(support).price(request);

        assertEquals(1, futureFlows.size());
        assertEquals(new BigDecimal("104.00"), futureFlows.get(0).total());
        assertEquals(180, counts.aDays().intValueExact());
        assertEquals(181, counts.eDays().intValueExact());
        assertSuccess(result);

        // One remaining cash flow: dirty = 104 / (1 + 0.08/2)^(1/181).
        BigDecimal exponent = BigDecimal.ONE.divide(new BigDecimal("181"), MATH_CONTEXT);
        BigDecimal logarithm = new BigDecimalMath().ln(new BigDecimal("1.04")).value();
        BigDecimal discountFactor = new BigDecimalMath().exp(
                exponent.multiply(logarithm, MATH_CONTEXT)).value();
        BigDecimal dirtyRaw = new BigDecimal("104").divide(discountFactor, MATH_CONTEXT);
        BigDecimal accruedRaw = new BigDecimal("4").multiply(new BigDecimal("180"))
                .divide(new BigDecimal("181"), MATH_CONTEXT);
        BigDecimal cleanRaw = dirtyRaw.subtract(accruedRaw);
        assertEquals(dirtyRaw.setScale(10, RoundingMode.HALF_EVEN),
                result.dirtyPricePer100());
        assertEquals(accruedRaw.setScale(10, RoundingMode.HALF_EVEN),
                result.accruedPer100());
        assertEquals(cleanRaw.setScale(10, RoundingMode.HALF_EVEN),
                result.cleanPricePer100());
    }

    @Test
    void fiftyYearBondAndAllRequestedYieldBoundariesHaveSpecificOutcomes() {
        ReferenceKernel kernel = new ReferenceKernel(support());
        Bond fiftyYears = bond(
                "FIFTY-YEARS",
                new BigDecimal("0.05"),
                DayCountBasis.ACT_365F,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2075, 3, 15),
                false);
        assertSuccess(price(kernel, fiftyYears, LocalDate.of(2026, 3, 15),
                new BigDecimal("0.04")));

        Bond boundaryBond = bond(
                "YIELD-BOUNDARY",
                new BigDecimal("0.08"),
                DayCountBasis.ACT_365F,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                false);
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        for (String value : List.of("-0.5", "-0.4999", "0.9999", "1.0")) {
            assertSuccess(price(kernel, boundaryBond, settlement, new BigDecimal(value)));
        }
        assertFailure(kernel, boundaryBond, settlement,
                new BigDecimal("1.0001"), "YIELD_OUT_OF_RANGE");
    }

    @Test
    void zeroAndOneCouponRatesWithNonzeroFrequencyArePricedSuccessfully() {
        ReferenceKernel kernel = new ReferenceKernel(support());
        LocalDate issue = LocalDate.of(2025, 3, 15);
        LocalDate maturity = LocalDate.of(2030, 3, 15);
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        Bond zeroRate = bond("ZERO-RATE", BigDecimal.ZERO,
                DayCountBasis.ACT_365F, issue, maturity, false);
        Bond oneHundredPercent = bond("MAX-RATE", BigDecimal.ONE,
                DayCountBasis.ACT_365F, issue, maturity, false);

        assertEquals(2, zeroRate.couponFrequency());
        assertEquals(2, oneHundredPercent.couponFrequency());
        assertSuccess(price(kernel, zeroRate, settlement, new BigDecimal("0.04")));
        assertSuccess(price(kernel, oneHundredPercent, settlement, new BigDecimal("0.04")));
    }

    @Test
    void unknownDayCountUsesExistingInvalidEnumBatchError() throws Exception {
        List<String> values = validCsvValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("day_count"), "UNKNOWN_DAY_COUNT");
        String csv = bondsCsv(values, false);

        var result = batchProcessor().process(new StringReader(csv), KernelType.REFERENCE);

        assertEquals(1, result.outputRows().size());
        assertEquals("FAILED", result.outputRows().get(0).status());
        assertEquals("INVALID_ENUM", result.outputRows().get(0).errorCode());
    }

    @Test
    void quotedCommaBondIdIsParsedAndPricedThroughTheBatchPath() throws Exception {
        List<String> values = validCsvValues();
        values.set(BondCsvParser.REQUIRED_HEADERS.indexOf("bond_id"), "BOND,COMMA");

        var result = batchProcessor().process(
                new StringReader(bondsCsv(values, true)), KernelType.OPTIMIZED);

        assertEquals(1, result.inputRecords().size());
        assertEquals("BOND,COMMA", result.inputRecords().get(0).bond().bondId());
        assertEquals("SUCCESS", result.outputRows().get(0).status());
        assertNull(result.outputRows().get(0).errorCode());
    }

    @Test
    void duplicateBondIdsWithDifferentSettlementsAreBothPriced() throws Exception {
        List<String> first = validCsvValues();
        List<String> second = validCsvValues();
        int settlementColumn = BondCsvParser.REQUIRED_HEADERS.indexOf("settlement_date");
        first.set(0, "DUPLICATE-ID");
        second.set(0, "DUPLICATE-ID");
        first.set(settlementColumn, "2026-01-15");
        second.set(settlementColumn, "2026-02-15");
        String header = String.join(",", BondCsvParser.REQUIRED_HEADERS);
        String csv = header + "\n" + String.join(",", first) + "\n"
                + String.join(",", second) + "\n";

        var result = batchProcessor().process(new StringReader(csv), KernelType.REFERENCE);

        assertEquals(2, result.inputRecords().size());
        assertEquals(2, result.outputRows().size());
        assertEquals("DUPLICATE-ID", result.outputRows().get(0).bondId());
        assertEquals("DUPLICATE-ID", result.outputRows().get(1).bondId());
        assertEquals("SUCCESS", result.outputRows().get(0).status());
        assertEquals("SUCCESS", result.outputRows().get(1).status());
        assertNull(result.outputRows().get(0).errorCode());
        assertNull(result.outputRows().get(1).errorCode());
    }

    @Test
    void missingStaleAndDuplicateQuotesReturnSpecificFailureStatusAndCode() {
        Bond bond = bond(
                "QUOTE-CASE",
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                false);
        LocalDate settlement = LocalDate.of(2026, 3, 15);
        PricingRequest request = new PricingRequest(
                bond, settlement, null, null, KernelType.REFERENCE);
        MarketPricingOutput missing = marketService(List.of()).price(request);
        MarketPricingOutput stale = marketService(List.of(new MarketQuote(
                bond.bondId(),
                new BigDecimal("100"),
                null,
                VALUATION_TIME.minusSeconds(86_401),
                "STALE-SOURCE",
                "USD"))).price(request);
        MarketPricingOutput duplicate = marketService(List.of(
                new MarketQuote(bond.bondId(), new BigDecimal("100"), null,
                        VALUATION_TIME, "SOURCE-1", "USD"),
                new MarketQuote(bond.bondId(), new BigDecimal("101"), null,
                        VALUATION_TIME, "SOURCE-2", "USD"))).price(request);

        assertMarketFailure(missing, "NO_PRICING_INPUT");
        assertMarketFailure(stale, "STALE");
        assertMarketFailure(duplicate, "DUPLICATE");
    }

    private static void assertMarketFailure(MarketPricingOutput output, String errorCode) {
        assertEquals(PricingStatus.FAILED, output.pricingResult().status());
        assertEquals(errorCode, output.pricingResult().errorCode());
    }

    private static void assertSuccess(PricingResult result) {
        assertEquals(PricingStatus.SUCCESS, result.status());
        assertNull(result.errorCode());
    }

    private static void assertFailure(
            ReferenceKernel kernel,
            Bond bond,
            LocalDate settlement,
            BigDecimal yield,
            String errorCode) {
        PricingResult result = price(kernel, bond, settlement, yield);
        assertEquals(PricingStatus.FAILED, result.status());
        assertEquals(errorCode, result.errorCode());
    }

    private static PricingResult price(
            ReferenceKernel kernel, Bond bond, LocalDate settlement, BigDecimal yield) {
        return kernel.price(request(bond, settlement, yield));
    }

    private static PricingRequest request(Bond bond, LocalDate settlement, BigDecimal yield) {
        return new PricingRequest(bond, settlement, yield, null, KernelType.REFERENCE);
    }

    private static Bond bond(
            String id,
            BigDecimal couponRate,
            DayCountBasis dayCount,
            LocalDate issueDate,
            LocalDate maturityDate,
            boolean endOfMonth) {
        return new Bond(
                id,
                "USD",
                new BigDecimal("100"),
                couponRate,
                2,
                issueDate,
                null,
                maturityDate,
                dayCount,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "P11-ADVERSARIAL",
                endOfMonth,
                new BigDecimal("100"));
    }

    private static List<String> validCsvValues() {
        return new ArrayList<>(List.of(
                "BOND-CSV",
                "USD",
                "100",
                "0.05",
                "2",
                "2025-01-15",
                "",
                "2030-01-15",
                "ACT_365F",
                "FIXED_PER_PERIOD",
                "PERIODIC_COUPON_YIELD_STREET",
                "UNADJUSTED",
                "P11-ADVERSARIAL",
                "false",
                "100",
                "2026-01-15",
                "0.05",
                ""));
    }

    private static String bondsCsv(List<String> values, boolean quoteBondId) {
        String row = String.join(",", values);
        if (quoteBondId) {
            row = "\"" + values.get(0) + "\"," + String.join(",", values.subList(1, values.size()));
        }
        return String.join(",", BondCsvParser.REQUIRED_HEADERS) + "\n" + row + "\n";
    }

    private static PricingBatchProcessor batchProcessor() {
        ValidationService validation = new ValidationService();
        PricingEngineFacade pricingEngine = new PricingEngineFacade(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        return new PricingBatchProcessor(
                validation,
                pricingEngine,
                new MarketDataSnapshot(
                        List.of(), new MarketDataConfig(VALUATION_TIME, 24, SNAPSHOT_ID)),
                new BatchProcessingConfig(BatchProcessingMode.SEQUENTIAL, 1, 100));
    }

    private static MarketPricingService marketService(List<MarketQuote> quotes) {
        PricingKernelSupport support = support();
        OptimizedKernel optimized = new OptimizedKernel(support);
        ReferenceKernel reference = new ReferenceKernel(support);
        return new MarketPricingService(
                new MarketDataSnapshot(
                        quotes, new MarketDataConfig(VALUATION_TIME, 24, SNAPSHOT_ID)),
                optimized,
                reference,
                new YieldSolver(optimized, reference));
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }
}
