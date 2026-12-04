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
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvRecord;
import com.yubi.bondengine.io.CsvTable;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolveStatus;
import com.yubi.bondengine.yieldsolver.YieldSolver;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoldenPricingTest {
    private static final Path GOLDEN_FILE =
            Path.of("data", "golden", "pricing_golden_cases.csv");
    private static final List<String> REQUIRED_HEADERS = List.of(
            "case_id",
            "issue_date",
            "settlement_date",
            "maturity_date",
            "coupon_rate",
            "yield",
            "coupon_frequency",
            "oracle_frequency",
            "day_count",
            "coupon_policy",
            "end_of_month",
            "redemption_per_100",
            "expected_clean",
            "expected_accrued",
            "expected_dirty",
            "reference_source",
            "tolerance");
    private static final Map<Integer, DayCountBasis> BASIS_CODES = Map.of(
            0, DayCountBasis.THIRTY_360_US,
            1, DayCountBasis.ACT_ACT_ICMA,
            2, DayCountBasis.ACT_360,
            3, DayCountBasis.ACT_365F,
            4, DayCountBasis.THIRTY_E_360);

    private static Summary summary;

    @TestFactory
    Stream<DynamicTest> pricesGoldenCasesWithBothKernels() throws IOException {
        List<GoldenCase> cases = readCases();
        assertEquals(12, cases.size(), "the golden file must contain G01-G12");
        summary = new Summary(cases);
        DayCountRegistry registry = new DayCountRegistry();
        PricingKernelSupport support = new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                registry,
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        ReferenceKernel referenceKernel = new ReferenceKernel(support);
        OptimizedKernel optimizedKernel = new OptimizedKernel(support);
        YieldSolver yieldSolver = new YieldSolver(optimizedKernel, referenceKernel);

        return cases.stream().map(goldenCase -> DynamicTest.dynamicTest(
                goldenCase.caseId(),
                () -> {
                    PricingResult reference = referenceKernel.price(
                            goldenCase.request(KernelType.REFERENCE));
                    PricingResult optimized = optimizedKernel.price(
                            goldenCase.request(KernelType.OPTIMIZED));

                    assertEquals(PricingStatus.SUCCESS, reference.status(),
                            reference.errorCode() + ": " + reference.errorMessage());
                    assertEquals(PricingStatus.SUCCESS, optimized.status(),
                            optimized.errorCode() + ": " + optimized.errorMessage());

                    if (goldenCase.expectedClean() != null) {
                        YieldResult solved = yieldSolver.solve(goldenCase.solveRequest());
                        assertEquals(YieldSolveStatus.SUCCESS, solved.status(),
                                goldenCase.caseId() + " inverse pricing status");
                        assertTrue(solved.yield().subtract(goldenCase.yield()).abs()
                                        .compareTo(new BigDecimal("1e-8")) < 0,
                                goldenCase.caseId() + " recovered yield differs from input");
                    }

                    if (!goldenCase.hasExpectedPrices()) {
                        summary.skipped++;
                        Assumptions.assumeTrue(false,
                                "Independent LibreOffice expected values are not populated");
                    }

                    assertFalse(goldenCase.referenceSource().isBlank(),
                            "reference_source is required when expected prices are populated");
                    assertWithinTolerance(
                            reference.cleanPricePer100(), goldenCase.expectedClean(),
                            goldenCase.tolerance(), goldenCase.caseId() + " reference clean");
                    assertWithinTolerance(
                            reference.accruedPer100(), goldenCase.expectedAccrued(),
                            goldenCase.tolerance(), goldenCase.caseId() + " reference accrued");
                    assertWithinTolerance(
                            reference.dirtyPricePer100(), goldenCase.expectedDirty(),
                            goldenCase.tolerance(), goldenCase.caseId() + " reference dirty");
                    assertWithinTolerance(
                            optimized.cleanPricePer100(), goldenCase.expectedClean(),
                            goldenCase.tolerance(), goldenCase.caseId() + " optimized clean");
                    assertWithinTolerance(
                            optimized.accruedPer100(), goldenCase.expectedAccrued(),
                            goldenCase.tolerance(), goldenCase.caseId() + " optimized accrued");
                    assertWithinTolerance(
                            optimized.dirtyPricePer100(), goldenCase.expectedDirty(),
                            goldenCase.tolerance(), goldenCase.caseId() + " optimized dirty");
                    summary.passed++;
                }));
    }

    @AfterAll
    static void printGoldenSummary() {
        if (summary != null) {
            int failed = summary.total - summary.passed - summary.skipped;
            System.out.printf(
                    "Golden pricing summary: total=%d populated=%d passed=%d failed=%d skipped=%d%n",
                    summary.total,
                    summary.populated,
                    summary.passed,
                    failed,
                    summary.skipped);
        }
    }

    private static List<GoldenCase> readCases() throws IOException {
        CsvTable table;
        try (var reader = Files.newBufferedReader(GOLDEN_FILE, StandardCharsets.UTF_8)) {
            table = new CsvReader().read(reader, REQUIRED_HEADERS);
        }
        List<GoldenCase> cases = new ArrayList<>(table.records().size());
        for (CsvRecord row : table.records()) {
            cases.add(parseCase(table.headers(), row));
        }
        return List.copyOf(cases);
    }

    private static GoldenCase parseCase(List<String> headers, CsvRecord row) {
        String caseId = field(headers, row, "case_id");
        int couponFrequency = Integer.parseInt(field(headers, row, "coupon_frequency"));
        int oracleFrequency = Integer.parseInt(field(headers, row, "oracle_frequency"));
        int expectedOracleFrequency = couponFrequency == 0 ? 2 : couponFrequency;
        if (oracleFrequency != expectedOracleFrequency) {
            throw new IllegalArgumentException(
                    caseId + " oracle_frequency does not match the effective period frequency");
        }

        DayCountBasis basis = parseBasis(field(headers, row, "day_count"), caseId);
        String eomValue = field(headers, row, "end_of_month");
        if (!eomValue.equalsIgnoreCase("true") && !eomValue.equalsIgnoreCase("false")) {
            throw new IllegalArgumentException(caseId + " end_of_month must be true or false");
        }
        CouponAmountPolicy couponPolicy = CouponAmountPolicy.valueOf(
                field(headers, row, "coupon_policy"));
        BigDecimal expectedClean = optionalDecimal(field(headers, row, "expected_clean"));
        BigDecimal expectedAccrued = optionalDecimal(field(headers, row, "expected_accrued"));
        BigDecimal expectedDirty = optionalDecimal(field(headers, row, "expected_dirty"));
        String referenceSource = field(headers, row, "reference_source");
        boolean endOfMonth = Boolean.parseBoolean(eomValue);

        Bond bond = new Bond(
                caseId,
                "USD",
                new BigDecimal("100"),
                new BigDecimal(field(headers, row, "coupon_rate")),
                couponFrequency,
                LocalDate.parse(field(headers, row, "issue_date")),
                null,
                LocalDate.parse(field(headers, row, "maturity_date")),
                basis,
                couponPolicy,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.MODIFIED_FOLLOWING,
                "GOLDEN",
                endOfMonth,
                new BigDecimal(field(headers, row, "redemption_per_100")));

        return new GoldenCase(
                caseId,
                bond,
                LocalDate.parse(field(headers, row, "settlement_date")),
                new BigDecimal(field(headers, row, "yield")),
                expectedClean,
                expectedAccrued,
                expectedDirty,
                referenceSource,
                new BigDecimal(field(headers, row, "tolerance")));
    }

    private static String field(List<String> headers, CsvRecord row, String name) {
        return row.fields().get(headers.indexOf(name));
    }

    private static DayCountBasis parseBasis(String value, String caseId) {
        try {
            DayCountBasis basis = BASIS_CODES.get(Integer.parseInt(value));
            if (basis != null) {
                return basis;
            }
        } catch (NumberFormatException ignored) {
            try {
                return DayCountBasis.valueOf(value);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        caseId + " has an unsupported day_count: " + value, exception);
            }
        }
        throw new IllegalArgumentException(caseId + " has an unsupported numeric day_count: " + value);
    }

    private static BigDecimal optionalDecimal(String value) {
        return value.isBlank() ? null : new BigDecimal(value);
    }

    private static void assertWithinTolerance(
            BigDecimal actual, BigDecimal expected, BigDecimal tolerance, String message) {
        BigDecimal difference = actual.subtract(expected).abs();
        assertTrue(difference.compareTo(tolerance) <= 0,
                message + " difference " + difference + " exceeds tolerance " + tolerance);
    }

    private record GoldenCase(
            String caseId,
            Bond bond,
            LocalDate settlementDate,
            BigDecimal yield,
            BigDecimal expectedClean,
            BigDecimal expectedAccrued,
            BigDecimal expectedDirty,
            String referenceSource,
            BigDecimal tolerance) {
        private boolean hasExpectedPrices() {
            return expectedClean != null && expectedAccrued != null && expectedDirty != null;
        }

        private PricingRequest request(KernelType kernel) {
            return new PricingRequest(bond, settlementDate, yield, null, kernel);
        }

        private PricingRequest solveRequest() {
            return new PricingRequest(
                    bond, settlementDate, null, expectedClean, KernelType.OPTIMIZED);
        }
    }

    private static final class Summary {
        private final int total;
        private final int populated;
        private int passed;
        private int skipped;

        private Summary(List<GoldenCase> cases) {
            total = cases.size();
            populated = (int) cases.stream().filter(GoldenCase::hasExpectedPrices).count();
        }
    }
}
