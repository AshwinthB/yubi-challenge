package com.yubi.bondengine.integration;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.io.BondCsvParser;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvRecord;
import com.yubi.bondengine.io.CsvTable;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeavyValidationFailureRegressionTest {
    private static final Path CASES =
            Path.of("data", "validation", "heavy", "failure_trace_input.csv");
    private static final Path EXPECTED =
            Path.of("data", "validation", "heavy", "decimal_reference.csv");
    private static final BigDecimal TOLERANCE = new BigDecimal("1e-8");
    private static final List<String> EXPECTED_HEADERS = List.of(
            "case_id", "clean_expected", "dirty_expected", "accrued_expected");

    @Test
    void allPreviouslyFailingValidCasesPriceWithinToleranceInBothKernels() throws Exception {
        List<BondCsvRecord> cases;
        try (Reader reader = Files.newBufferedReader(CASES)) {
            cases = new BondCsvParser(KernelType.REFERENCE).parse(reader);
        }
        Map<String, ExpectedPrices> expected = readExpected();
        PricingKernelSupport support = new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        ReferenceKernel referenceKernel = new ReferenceKernel(support);
        OptimizedKernel optimizedKernel = new OptimizedKernel(support);
        int negativeDscCases = 0;
        boolean foundWorstNumericalCase = false;
        boolean foundThirtyERejection = false;

        assertEquals(2809, cases.size());
        for (BondCsvRecord bondRecord : cases) {
            String bondId = bondRecord.bond().bondId();
            assertTrue(bondRecord.valid(), bondId + " must remain a valid supported input");
            ExpectedPrices oracle = expected.get(bondId);
            assertNotNull(oracle, "missing Decimal expectation for " + bondId);

            PricingRequest request = bondRecord.pricingRequest();
            PricingResult reference = referenceKernel.price(request);
            PricingResult optimized = optimizedKernel.price(new PricingRequest(
                    request.bond(),
                    request.settlementDate(),
                    request.yield(),
                    request.marketCleanPricePer100(),
                    KernelType.OPTIMIZED));

            assertEquals(PricingStatus.SUCCESS, reference.status(),
                    bondId + " ReferenceKernel: " + reference.errorMessage());
            assertEquals(PricingStatus.SUCCESS, optimized.status(),
                    bondId + " OptimizedKernel: " + optimized.errorMessage());
            assertPrice(reference, oracle, bondId + " ReferenceKernel");
            assertPrice(optimized, oracle, bondId + " OptimizedKernel");

            if (request.bond().dayCount()
                    == com.yubi.bondengine.domain.DayCountBasis.THIRTY_E_360
                    && support.prepare(request).fractionalExponent().signum() < 0) {
                negativeDscCases++;
            }
            foundWorstNumericalCase |= "BOND-066654".equals(bondId);
            foundThirtyERejection |= "BOND-001100".equals(bondId);
        }

        assertEquals(64, negativeDscCases);
        assertTrue(foundWorstNumericalCase, "worst numerical failure must be included");
        assertTrue(foundThirtyERejection, "30E/360 rejection must be included");
    }

    private static Map<String, ExpectedPrices> readExpected() throws Exception {
        CsvTable table;
        try (Reader reader = Files.newBufferedReader(EXPECTED)) {
            table = new CsvReader().readRows(reader, EXPECTED_HEADERS);
        }
        Map<String, ExpectedPrices> values = new HashMap<>();
        for (CsvRecord row : table.records()) {
            String clean = field(table, row, "clean_expected");
            if (clean.isBlank()) {
                continue;
            }
            values.put(
                    field(table, row, "case_id"),
                    new ExpectedPrices(
                            new BigDecimal(clean),
                            new BigDecimal(field(table, row, "dirty_expected")),
                            new BigDecimal(field(table, row, "accrued_expected"))));
        }
        return values;
    }

    private static String field(CsvTable table, CsvRecord row, String name) {
        return row.fields().get(table.headers().indexOf(name));
    }

    private static void assertPrice(
            PricingResult result, ExpectedPrices expected, String description) {
        assertWithin(result.cleanPricePer100(), expected.clean(), description + " clean");
        assertWithin(result.dirtyPricePer100(), expected.dirty(), description + " dirty");
        assertWithin(result.accruedPer100(), expected.accrued(), description + " accrued");
    }

    private static void assertWithin(BigDecimal actual, BigDecimal expected, String description) {
        assertTrue(actual.subtract(expected).abs().compareTo(TOLERANCE) <= 0,
                description + " differs from Decimal expectation: expected="
                        + expected + ", actual=" + actual);
    }

    private record ExpectedPrices(BigDecimal clean, BigDecimal dirty, BigDecimal accrued) {
    }
}
