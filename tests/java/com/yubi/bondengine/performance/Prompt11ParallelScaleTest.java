package com.yubi.bondengine.performance;

import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.batch.SyntheticBondGenerator;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.marketdata.MarketDataConfig;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.validation.ValidationService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Prompt11ParallelScaleTest {
    private static final int RECORDS = 100_000;
    private static final int WORKERS = 8;

    @Test
    void parallelProductionBatchPreservesOneHundredThousandInputAndOutputRecords() {
        ValidationService validation = new ValidationService();
        var input = new SyntheticBondGenerator().generate(
                RECORDS, KernelType.OPTIMIZED, validation);
        PricingEngineFacade pricingEngine = new PricingEngineFacade(
                new EngineConfig(ExecutionMode.BATCH, 2),
                new DayCountRegistry(),
                calendarId -> BusinessCalendar.of(calendarId, Set.of()));
        PricingBatchProcessor processor = new PricingBatchProcessor(
                validation,
                pricingEngine,
                new MarketDataSnapshot(
                        List.of(),
                        new MarketDataConfig(
                                Instant.parse("2026-12-04T00:00:00Z"), 24, "P11-SCALE")),
                new BatchProcessingConfig(BatchProcessingMode.PARALLEL, WORKERS, 1000));

        var result = processor.process(input, KernelType.OPTIMIZED);

        assertEquals(RECORDS, result.inputRecords().size());
        assertEquals(RECORDS, result.outputRows().size());
        assertEquals(95_000, result.outputRows().stream()
                .filter(row -> "SUCCESS".equals(row.status())).count());
        assertEquals(5_000, result.outputRows().stream()
                .filter(row -> "FAILED".equals(row.status())).count());
        assertEquals(5_000, result.outputRows().stream()
                .filter(row -> "INVALID_COUPON_RATE".equals(row.errorCode())).count());
        System.out.printf(
                "Prompt 11 parallel scale: input=%d output=%d succeeded=95000 failed=5000 workers=%d%n",
                RECORDS, result.outputRows().size(), WORKERS);
    }
}
