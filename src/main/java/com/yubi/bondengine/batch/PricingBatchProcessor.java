package com.yubi.bondengine.batch;

import com.yubi.bondengine.calendar.UnknownCalendarException;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.io.BondCsvParser;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.io.CsvReader;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.pricing.PricingEngineFacade;
import com.yubi.bondengine.pricing.PricingFailureException;
import com.yubi.bondengine.schedule.UnsupportedStubException;
import com.yubi.bondengine.validation.ValidationService;

import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Objects;

public final class PricingBatchProcessor {
    private final ValidationService validationService;
    private final PricingEngineFacade pricingEngine;
    private final MarketDataSnapshot marketDataSnapshot;
    private final BatchProcessingConfig processingConfig;

    public PricingBatchProcessor(
            ValidationService validationService,
            PricingEngineFacade pricingEngine,
            MarketDataSnapshot marketDataSnapshot) {
        this(
                validationService,
                pricingEngine,
                marketDataSnapshot,
                BatchProcessingConfig.sequentialDefaults());
    }

    public PricingBatchProcessor(
            ValidationService validationService,
            PricingEngineFacade pricingEngine,
            MarketDataSnapshot marketDataSnapshot,
            BatchProcessingConfig processingConfig) {
        this.validationService = Objects.requireNonNull(
                validationService, "validationService must not be null");
        this.pricingEngine = Objects.requireNonNull(
                pricingEngine, "pricingEngine must not be null");
        this.marketDataSnapshot = Objects.requireNonNull(
                marketDataSnapshot, "marketDataSnapshot must not be null");
        this.processingConfig = Objects.requireNonNull(
                processingConfig, "processingConfig must not be null");
    }

    public BatchPricingResult process(Reader bondsCsv, KernelType kernel) throws IOException {
        Objects.requireNonNull(kernel, "kernel must not be null");
        List<BondCsvRecord> inputRecords = new BondCsvParser(
                new CsvReader(), validationService, kernel).parse(bondsCsv);
        return process(inputRecords, kernel);
    }

    public BatchPricingResult process(List<BondCsvRecord> inputRecords, KernelType kernel) {
        return process(inputRecords, kernel, processingConfig, null);
    }

    public BatchPricingResult process(
            List<BondCsvRecord> inputRecords,
            KernelType kernel,
            BatchProcessingConfig config,
            long[] recordLatenciesNanos) {
        Objects.requireNonNull(kernel, "kernel must not be null");
        List<BondCsvRecord> records = List.copyOf(
                Objects.requireNonNull(inputRecords, "inputRecords must not be null"));
        BatchProcessor batchProcessor = new BatchProcessor(config);
        List<PricingOutputRow> outputRows = batchProcessor.process(
                records,
                kernel,
                marketDataSnapshot.snapshotId(),
                input -> processRecord(input, kernel),
                recordLatenciesNanos);
        return new BatchPricingResult(records, outputRows);
    }

    private PricingOutputRow processRecord(BondCsvRecord input, KernelType kernel) {
        if (!input.valid()) {
            return PricingOutputRow.failed(
                    input,
                    kernel,
                    marketDataSnapshot.snapshotId(),
                    input.validationResult().errors().get(0));
        }
        try {
            PricingResult result = pricingEngine.price(input.pricingRequest(), marketDataSnapshot);
            return PricingOutputRow.from(
                    input, kernel, marketDataSnapshot.snapshotId(), result);
        } catch (PricingFailureException exception) {
            return PricingOutputRow.failed(
                    input, kernel, marketDataSnapshot.snapshotId(),
                    exception.errorCode(), exception.getMessage());
        } catch (UnsupportedStubException exception) {
            return PricingOutputRow.failed(
                    input, kernel, marketDataSnapshot.snapshotId(),
                    "UNSUPPORTED_STUB", exception.getMessage());
        } catch (UnknownCalendarException exception) {
            return PricingOutputRow.failed(
                    input, kernel, marketDataSnapshot.snapshotId(),
                    "UNKNOWN_CALENDAR", exception.getMessage());
        } catch (IllegalArgumentException exception) {
            return PricingOutputRow.failed(
                    input, kernel, marketDataSnapshot.snapshotId(),
                    "INVALID_REQUEST", exception.getMessage());
        }
    }
}
