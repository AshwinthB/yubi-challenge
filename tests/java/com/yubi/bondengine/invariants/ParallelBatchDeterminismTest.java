package com.yubi.bondengine.invariants;

import com.yubi.bondengine.batch.BatchPricingResult;
import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.batch.PricingOutputRow;
import com.yubi.bondengine.batch.SyntheticBondGenerator;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.PricingResultsCsvWriter;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.validation.ValidationService;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ParallelBatchDeterminismTest {
    private static final int RECORDS = 10_000;
    private static final int[] WORKER_COUNTS = {1, 2, 4, 8};

    @Test
    void sequentialAndParallelRunsAreNumericallyAndByteIdentical() throws IOException {
        ValidationService validationService = new ValidationService();
        PricingBatchProcessor processor = processor(validationService);
        SyntheticBondGenerator generator = new SyntheticBondGenerator();
        PricingResultsCsvWriter csvWriter = new PricingResultsCsvWriter();

        for (KernelType kernel : KernelType.values()) {
            List<com.yubi.bondengine.io.BondCsvRecord> input =
                    generator.generate(RECORDS, kernel, validationService);
            assertEquals(500, input.stream().filter(record -> !record.valid()).count());

            BatchPricingResult baseline = processor.process(
                    input,
                    kernel,
                    new BatchProcessingConfig(BatchProcessingMode.SEQUENTIAL, 1, 1000),
                    null);
            byte[] baselineCsv = csvWriter.write(baseline.outputRows());
            assertEquals(RECORDS, baseline.outputRows().size());

            for (int repeat = 0; repeat < 2; repeat++) {
                BatchPricingResult repeated = processor.process(
                        input,
                        kernel,
                        new BatchProcessingConfig(BatchProcessingMode.SEQUENTIAL, 1, 1000),
                        null);
                assertArrayEquals(baselineCsv, csvWriter.write(repeated.outputRows()));
                assertNumericallyEqual(baseline.outputRows(), repeated.outputRows(), kernel);
            }

            for (int workers : WORKER_COUNTS) {
                BatchPricingResult parallel = processor.process(
                        input,
                        kernel,
                        new BatchProcessingConfig(BatchProcessingMode.PARALLEL, workers, 1000),
                        null);
                assertNumericallyEqual(baseline.outputRows(), parallel.outputRows(), kernel);
                assertArrayEquals(baselineCsv, csvWriter.write(parallel.outputRows()));
            }
        }
    }

    private static PricingBatchProcessor processor(ValidationService validationService) {
        PricingEngineFacade pricingEngine = new PricingEngineFacade(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        MarketDataSnapshot snapshot = new MarketDataSnapshot(
                List.of(),
                new MarketDataConfig(
                        Instant.parse("2026-12-04T00:00:00Z"),
                        24,
                        "PARALLEL-DETERMINISM"));
        return new PricingBatchProcessor(
                validationService,
                pricingEngine,
                snapshot,
                new BatchProcessingConfig(BatchProcessingMode.SEQUENTIAL, 1, 1000));
    }

    private static void assertNumericallyEqual(
            List<PricingOutputRow> expected,
            List<PricingOutputRow> actual,
            KernelType kernel) {
        assertEquals(expected.size(), actual.size());
        for (int index = 0; index < expected.size(); index++) {
            PricingOutputRow left = expected.get(index);
            PricingOutputRow right = actual.get(index);
            assertEquals(left.bondId(), right.bondId());
            assertEquals(left.status(), right.status());
            assertEquals(left.errorCode(), right.errorCode());
            BigDecimal[] leftNumbers = numericValues(left);
            BigDecimal[] rightNumbers = numericValues(right);
            for (int field = 0; field < leftNumbers.length; field++) {
                if (leftNumbers[field] == null || rightNumbers[field] == null) {
                    assertEquals(leftNumbers[field], rightNumbers[field]);
                } else if (kernel == KernelType.REFERENCE) {
                    assertEquals(0, leftNumbers[field].compareTo(rightNumbers[field]));
                } else {
                    assertEquals(
                            Double.doubleToLongBits(leftNumbers[field].doubleValue()),
                            Double.doubleToLongBits(rightNumbers[field].doubleValue()));
                }
            }
        }
    }

    private static BigDecimal[] numericValues(PricingOutputRow row) {
        BigDecimal[] values = {
                row.yield(),
                row.cleanPricePer100(),
                row.accruedPer100(),
                row.dirtyPricePer100(),
                row.macaulayDuration(),
                row.modifiedDuration(),
                row.convexity(),
                row.dv01Per100()
        };
        return values;
    }
}
