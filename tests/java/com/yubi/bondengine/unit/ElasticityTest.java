package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DemandObservation;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.elasticity.ArcElasticityCalculator;
import com.yubi.bondengine.elasticity.ArcElasticityStatus;
import com.yubi.bondengine.elasticity.DemandDataGenerator;
import com.yubi.bondengine.elasticity.DemandElasticityPipeline;
import com.yubi.bondengine.elasticity.DemandPipelineResult;
import com.yubi.bondengine.elasticity.ElasticityRegressionStatus;
import com.yubi.bondengine.elasticity.LogLogOls;
import com.yubi.bondengine.elasticity.LogLogOlsResult;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.io.CsvTable;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ElasticityTest {
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;

    @Test
    void seededSyntheticDataRecoversTheConfiguredNegativeElasticity() {
        List<DemandObservation> observations =
                new DemandDataGenerator().generate(500, 2.0, -8.0);

        LogLogOlsResult result = new LogLogOls().fit(observations);

        assertEquals(ElasticityRegressionStatus.SUCCESS, result.status());
        assertEquals(500, result.n());
        assertTrue(StrictMath.abs(result.beta() + 8.0) < 0.5);
        assertTrue(observations.stream().allMatch(observation ->
                observation.pricePer100().compareTo(new BigDecimal("94")) >= 0
                        && observation.pricePer100().compareTo(new BigDecimal("106")) <= 0
                        && observation.yield() == null));
    }

    @Test
    void generatedCsvUsesRequiredHeaderAndSyntheticRows(@TempDir Path tempDirectory)
            throws IOException {
        Path output = tempDirectory.resolve("demand.csv");
        new DemandDataGenerator().writeCsv(output, 500, 2.0, -8.0);

        CsvTable table;
        try (var reader = Files.newBufferedReader(output, StandardCharsets.UTF_8)) {
            table = new CsvReader().read(reader, List.of(
                    "issue_id", "price_per_100", "yield", "quantity",
                    "observation_id", "data_type"));
        }

        assertEquals(500, table.records().size());
        assertTrue(table.records().stream().allMatch(row ->
                row.fields().get(2).isBlank()
                        && row.fields().get(5).equals("SYNTHETIC")));
    }

    @Test
    void noiseFreeLogLogDataRecoversSlopeAndPerfectFit() {
        double alpha = 1.75;
        double beta = -2.4;
        List<DemandObservation> observations = List.of(
                noiseFreeObservation(94, alpha, beta, "N1"),
                noiseFreeObservation(98, alpha, beta, "N2"),
                noiseFreeObservation(102, alpha, beta, "N3"),
                noiseFreeObservation(106, alpha, beta, "N4"));

        LogLogOlsResult result = new LogLogOls().fit(observations);

        assertEquals(ElasticityRegressionStatus.SUCCESS, result.status());
        assertTrue(StrictMath.abs(result.beta() - beta) < 1e-9);
        assertTrue(StrictMath.abs(result.rSquared() - 1.0) < 1e-9);
    }

    @Test
    void arcElasticityMatchesTheHandCalculatedMidpointCase() {
        DemandObservation first = observation("A", "100", "1000");
        DemandObservation second = observation("B", "102", "850");
        ArcElasticityCalculator calculator = new ArcElasticityCalculator();

        double elasticity = calculator.calculate(first, second).elasticity();

        assertEquals(ArcElasticityStatus.SUCCESS, calculator.calculate(first, second).status());
        assertEquals(-8.1892, StrictMath.round(elasticity * 10000.0) / 10000.0, 0.0);
        var equalPrice = calculator.calculate(first, observation("C", "100", "900"));
        assertEquals(ArcElasticityStatus.UNDEFINED_ELASTICITY, equalPrice.status());
        assertNull(equalPrice.elasticity());
    }

    @Test
    void regressionReportsSpecifiedValidationStatuses() {
        LogLogOls regression = new LogLogOls();
        DemandObservation invalid = observation("BAD", "0", "10");

        assertEquals(ElasticityRegressionStatus.INSUFFICIENT_DATA,
                regression.fit(List.of(invalid, observation("B", "100", "20"))).status());
        assertEquals(ElasticityRegressionStatus.INVALID_OBSERVATION,
                regression.fit(List.of(
                        observation("A", "100", "10"),
                        observation("B", "101", "-1"),
                        observation("C", "102", "8"))).status());
        assertEquals(ElasticityRegressionStatus.INVALID_OBSERVATION,
                regression.fit(List.of(
                        observation("A", "-100", "10"),
                        observation("B", "101", "8"),
                        observation("C", "102", "9"))).status());
        assertEquals(ElasticityRegressionStatus.ZERO_PRICE_VARIANCE,
                regression.fit(List.of(
                        observation("A", "100", "10"),
                        observation("B", "100", "20"),
                        observation("C", "100", "30"))).status());
        LogLogOlsResult constantQuantity = regression.fit(List.of(
                observation("A", "99", "10"),
                observation("B", "100", "10"),
                observation("C", "101", "10")));
        assertEquals(ElasticityRegressionStatus.SUCCESS, constantQuantity.status());
        assertEquals(0.0, constantQuantity.beta(), 0.0);
        assertEquals(0.0, constantQuantity.rSquared(), 0.0);
    }

    @Test
    void higherCandidateYieldRaisesExpectedQuantityForNegativeElasticity() {
        Bond bond = Prompt4TestFixtures.regularBond(
                DayCountBasis.ACT_ACT_ICMA, CouponAmountPolicy.FIXED_PER_PERIOD);
        PricingKernelSupport support = support();
        DemandElasticityPipeline pipeline = new DemandElasticityPipeline(
                new ReferenceKernel(support),
                new OptimizedKernel(support),
                "PIPELINE-SNAPSHOT");
        LogLogOlsResult model = new LogLogOlsResult(
                2.0, -8.0, 500, 0.99, ElasticityRegressionStatus.SUCCESS);

        DemandPipelineResult lowYield = pipeline.evaluate(
                bond, LocalDate.of(2026, 3, 15), new BigDecimal("0.04"),
                KernelType.REFERENCE, model);
        DemandPipelineResult highYield = pipeline.evaluate(
                bond, LocalDate.of(2026, 3, 15), new BigDecimal("0.12"),
                KernelType.REFERENCE, model);
        BigDecimal expectedProceeds = highYield.expectedQuantity()
                .multiply(highYield.cleanPricePer100(), MATH_CONTEXT)
                .divide(new BigDecimal("100"), MATH_CONTEXT);

        assertTrue(highYield.cleanPricePer100().compareTo(lowYield.cleanPricePer100()) < 0);
        assertTrue(highYield.expectedQuantity().compareTo(lowYield.expectedQuantity()) > 0);
        assertEquals(0, highYield.expectedProceeds().compareTo(expectedProceeds));
        assertEquals("PIPELINE-SNAPSHOT", highYield.marketSnapshotId());
    }

    private static DemandObservation noiseFreeObservation(
            double price, double alpha, double beta, String id) {
        double quantity = StrictMath.exp(alpha + beta * StrictMath.log(price));
        return new DemandObservation(
                id,
                BigDecimal.valueOf(price),
                null,
                BigDecimal.valueOf(quantity),
                id);
    }

    private static DemandObservation observation(String id, String price, String quantity) {
        return new DemandObservation(
                id, new BigDecimal(price), null, new BigDecimal(quantity), id);
    }

    private static PricingKernelSupport support() {
        return new PricingKernelSupport(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
    }

}
