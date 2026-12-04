package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.batch.BatchProcessor;
import com.yubi.bondengine.batch.PricingOutputRow;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.validation.ValidationService;
import com.yubi.bondengine.batch.SyntheticBondGenerator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BatchProcessorTest {
    @Test
    void parallelProcessingPreservesOrderAndTurnsUnexpectedRecordExceptionsIntoFailedRows() {
        KernelType kernel = KernelType.REFERENCE;
        List<BondCsvRecord> input = new SyntheticBondGenerator().generate(
                5, kernel, new ValidationService());
        BatchProcessor processor = new BatchProcessor(
                new BatchProcessingConfig(BatchProcessingMode.PARALLEL, 4, 2));

        List<PricingOutputRow> output = processor.process(
                input,
                kernel,
                "TEST-SNAPSHOT",
                record -> {
                    if (record.bond().bondId().equals("SYN-000002")) {
                        throw new IllegalStateException("synthetic record failure");
                    }
                    return PricingOutputRow.failed(
                            record, kernel, "TEST-SNAPSHOT", "TEST", "completed");
                });

        assertEquals(
                input.stream().map(record -> record.bond().bondId()).toList(),
                output.stream().map(PricingOutputRow::bondId).toList());
        assertEquals("UNEXPECTED_RECORD_ERROR", output.get(1).errorCode());
        assertEquals("synthetic record failure", output.get(1).errorMessage());
        assertEquals("TEST", output.get(2).errorCode());
    }
}
