package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.MarketQuote;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import com.yubi.bondengine.marketdata.MarketDataCsvParser;
import com.yubi.bondengine.marketdata.MarketDataFormatException;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.marketdata.MarketPricingOutput;
import com.yubi.bondengine.marketdata.MarketPricingService;
import com.yubi.bondengine.marketdata.MarketQuoteAssessment;
import com.yubi.bondengine.marketdata.MarketQuoteStatus;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketDataTest {
    private static final Instant VALUATION_TIMESTAMP = Instant.parse("2026-12-04T00:00:00Z");
    private static final String SNAPSHOT_ID = "TEST-SNAPSHOT";

    @Test
    void assessesEveryQuoteStatusAndAcceptsTheExactAgeBoundary() {
        MarketDataSnapshot snapshot = new MarketDataSnapshot(List.of(
                quote("OK", new BigDecimal("100"), VALUATION_TIMESTAMP.minusSeconds(86400),
                        "USD"),
                quote("STALE", new BigDecimal("100"), VALUATION_TIMESTAMP.minusSeconds(86401),
                        "USD"),
                quote("INVALID", BigDecimal.ZERO, VALUATION_TIMESTAMP, "USD"),
                quote("MISMATCH", new BigDecimal("100"), VALUATION_TIMESTAMP, "EUR"),
                quote("MISSING-TIME", new BigDecimal("100"), null, "USD"),
                quote("DUPLICATE", null, null, "EUR"),
                quote("DUPLICATE", BigDecimal.ZERO, VALUATION_TIMESTAMP.minusSeconds(100000),
                        "USD")),
                config());

        assertEquals(MarketQuoteStatus.OK, assess(snapshot, "OK", "USD").status());
        assertEquals(MarketQuoteStatus.STALE, assess(snapshot, "STALE", "USD").status());
        assertEquals(MarketQuoteStatus.INVALID_PRICE,
                assess(snapshot, "INVALID", "USD").status());
        assertEquals(MarketQuoteStatus.CURRENCY_MISMATCH,
                assess(snapshot, "MISMATCH", "USD").status());
        assertEquals(MarketQuoteStatus.MISSING_TIMESTAMP,
                assess(snapshot, "MISSING-TIME", "USD").status());
        List<MarketQuoteAssessment> duplicates = snapshot.assess("DUPLICATE", "USD");
        assertEquals(2, duplicates.size());
        assertEquals(MarketQuoteStatus.DUPLICATE, duplicates.get(0).status());
        assertEquals(MarketQuoteStatus.DUPLICATE, duplicates.get(1).status());
    }

    @Test
    void csvParserReadsRequestedColumnsAndAllowsMissingOptionalFields() throws IOException {
        String csv = "bond_id,clean_price_per_100,yield,timestamp,source_id,currency\r\n"
                + "B1,99.5,0.07,2026-12-04T00:00:00Z,SRC,USD\r\n"
                + "B2,100,,2026-12-03T00:00:00Z,SRC,EUR\r\n"
                + "B3,,, ,SRC,JPY\r\n";

        List<MarketQuote> quotes = new MarketDataCsvParser().parse(new StringReader(csv));

        assertEquals(3, quotes.size());
        assertEquals(new BigDecimal("99.5"), quotes.get(0).cleanPricePer100());
        assertEquals(new BigDecimal("0.07"), quotes.get(0).yield());
        assertEquals(Instant.parse("2026-12-04T00:00:00Z"), quotes.get(0).timestamp());
        assertNull(quotes.get(1).yield());
        assertNull(quotes.get(2).cleanPricePer100());
        assertNull(quotes.get(2).timestamp());
    }

    @Test
    void malformedTimestampIsReportedAsMarketDataFormatError() {
        String csv = "bond_id,clean_price_per_100,yield,timestamp,source_id,currency\n"
                + "B1,99,,,SRC,USD\n"
                + "B2,99,,not-a-time,SRC,USD\n";

        org.junit.jupiter.api.Assertions.assertThrows(
                MarketDataFormatException.class,
                () -> new MarketDataCsvParser().parse(new StringReader(csv)));
    }

    @Test
    void explicitYieldIgnoresQuotesAndEveryOutputHasSnapshotId() {
        Bond bond = bond("B1");
        MarketDataSnapshot snapshot = new MarketDataSnapshot(List.of(
                quote("B1", BigDecimal.ZERO, VALUATION_TIMESTAMP.minusSeconds(100000), "EUR"),
                quote("B1", new BigDecimal("99"), VALUATION_TIMESTAMP, "USD")), config());
        MarketPricingService service = service(snapshot);
        PricingRequest request = new PricingRequest(
                bond,
                LocalDate.of(2026, 3, 15),
                new BigDecimal("0.06"),
                null,
                KernelType.REFERENCE);

        MarketPricingOutput output = service.price(request);

        assertEquals(SNAPSHOT_ID, output.marketSnapshotId());
        assertEquals(PricingStatus.SUCCESS, output.pricingResult().status());
    }

    @Test
    void rejectsAmbiguousAndMissingPricingInputs() {
        Bond bond = bond("B1");
        MarketPricingService service = service(new MarketDataSnapshot(List.of(), config()));
        LocalDate settlement = LocalDate.of(2026, 3, 15);

        MarketPricingOutput ambiguous = service.price(new PricingRequest(
                bond, settlement, new BigDecimal("0.06"), new BigDecimal("99"), KernelType.REFERENCE));
        MarketPricingOutput missing = service.price(new PricingRequest(
                bond, settlement, null, null, KernelType.REFERENCE));

        assertEquals("AMBIGUOUS_PRICING_INPUT", ambiguous.pricingResult().errorCode());
        assertEquals("NO_PRICING_INPUT", missing.pricingResult().errorCode());
        assertEquals(SNAPSHOT_ID, ambiguous.marketSnapshotId());
        assertEquals(SNAPSHOT_ID, missing.marketSnapshotId());
    }

    @Test
    void rowPriceTakesPrecedenceOverQuoteAndIsSolved() {
        Bond bond = bond("B1");
        PricingKernelSupport support = support();
        BigDecimal knownYield = new BigDecimal("0.071");
        BigDecimal cleanPrice = new ReferenceKernel(support).price(new PricingRequest(
                bond,
                LocalDate.of(2026, 3, 15),
                knownYield,
                null,
                KernelType.REFERENCE)).cleanPricePer100();
        MarketDataSnapshot snapshot = new MarketDataSnapshot(List.of(
                quote("B1", BigDecimal.ZERO, VALUATION_TIMESTAMP.minusSeconds(100000), "EUR")),
                config());

        MarketPricingOutput output = service(snapshot).price(new PricingRequest(
                bond,
                LocalDate.of(2026, 3, 15),
                null,
                cleanPrice,
                KernelType.OPTIMIZED));

        assertEquals(PricingStatus.SUCCESS, output.pricingResult().status());
        assertTrue(output.pricingResult().yield().subtract(knownYield).abs()
                .compareTo(new BigDecimal("1e-8")) < 0);
    }

    @Test
    void validQuoteCleanPriceIsSolvedInsteadOfUsingItsYieldMetadata() {
        Bond bond = bond("B1");
        BigDecimal knownYield = new BigDecimal("0.071");
        BigDecimal cleanPrice = new ReferenceKernel(support()).price(new PricingRequest(
                bond,
                LocalDate.of(2026, 3, 15),
                knownYield,
                null,
                KernelType.REFERENCE)).cleanPricePer100();
        MarketDataSnapshot snapshot = new MarketDataSnapshot(List.of(new MarketQuote(
                "B1",
                cleanPrice,
                new BigDecimal("0.09"),
                VALUATION_TIMESTAMP,
                "TEST-SOURCE",
                "USD")), config());

        MarketPricingOutput output = service(snapshot).price(new PricingRequest(
                bond, LocalDate.of(2026, 3, 15), null, null, KernelType.REFERENCE));

        assertEquals(PricingStatus.SUCCESS, output.pricingResult().status());
        assertTrue(output.pricingResult().yield().subtract(knownYield).abs()
                .compareTo(new BigDecimal("1e-8")) < 0);
    }

    @Test
    void unusableQuoteStatusesFailInsteadOfFallingBack() {
        Bond bond = bond("B1");
        List<MarketQuote> quotes = new ArrayList<>();
        quotes.add(quote("B1", new BigDecimal("100"),
                VALUATION_TIMESTAMP.minusSeconds(86401), "USD"));
        MarketPricingOutput stale = service(new MarketDataSnapshot(quotes, config())).price(
                new PricingRequest(bond, LocalDate.of(2026, 3, 15), null, null,
                        KernelType.REFERENCE));
        quotes.set(0, quote("B1", BigDecimal.ZERO, VALUATION_TIMESTAMP, "USD"));
        MarketPricingOutput invalid = service(new MarketDataSnapshot(quotes, config())).price(
                new PricingRequest(bond, LocalDate.of(2026, 3, 15), null, null,
                        KernelType.REFERENCE));
        quotes.set(0, quote("B1", new BigDecimal("100"), VALUATION_TIMESTAMP, "EUR"));
        MarketPricingOutput mismatch = service(new MarketDataSnapshot(quotes, config())).price(
                new PricingRequest(bond, LocalDate.of(2026, 3, 15), null, null,
                        KernelType.REFERENCE));
        quotes.clear();
        quotes.add(quote("B1", new BigDecimal("100"), VALUATION_TIMESTAMP, "USD"));
        quotes.add(quote("B1", new BigDecimal("101"), VALUATION_TIMESTAMP, "USD"));
        MarketPricingOutput duplicate = service(new MarketDataSnapshot(quotes, config())).price(
                new PricingRequest(bond, LocalDate.of(2026, 3, 15), null, null,
                        KernelType.REFERENCE));

        assertEquals("STALE", stale.pricingResult().errorCode());
        assertEquals("INVALID_PRICE", invalid.pricingResult().errorCode());
        assertEquals("CURRENCY_MISMATCH", mismatch.pricingResult().errorCode());
        assertEquals("DUPLICATE", duplicate.pricingResult().errorCode());
    }

    private static MarketQuoteAssessment assess(
            MarketDataSnapshot snapshot, String bondId, String currency) {
        return snapshot.assess(bondId, currency).get(0);
    }

    private static MarketQuote quote(
            String bondId, BigDecimal price, Instant timestamp, String currency) {
        return new MarketQuote(bondId, price, null, timestamp, "TEST-SOURCE", currency);
    }

    private static MarketDataConfig config() {
        return new MarketDataConfig(VALUATION_TIMESTAMP, 24, SNAPSHOT_ID);
    }

    private static MarketPricingService service(MarketDataSnapshot snapshot) {
        PricingKernelSupport support = support();
        OptimizedKernel optimized = new OptimizedKernel(support);
        ReferenceKernel reference = new ReferenceKernel(support);
        return new MarketPricingService(
                snapshot, optimized, reference, new YieldSolver(optimized, reference));
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }

    private static Bond bond(String id) {
        return Prompt4TestFixtures.bond(
                id,
                2,
                new BigDecimal("0.08"),
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                com.yubi.bondengine.domain.BusinessDayConvention.UNADJUSTED,
                "TEST");
    }
}
