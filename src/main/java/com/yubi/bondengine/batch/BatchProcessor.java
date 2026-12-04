package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.BondCsvRecord;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.function.Function;

public final class BatchProcessor {
    private final BatchProcessingConfig config;
    private final IntFunction<ExecutorService> executorFactory;

    public BatchProcessor(BatchProcessingConfig config) {
        this(config, Executors::newFixedThreadPool);
    }

    BatchProcessor(
            BatchProcessingConfig config,
            IntFunction<ExecutorService> executorFactory) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.executorFactory = Objects.requireNonNull(
                executorFactory, "executorFactory must not be null");
    }

    public List<PricingOutputRow> process(
            List<BondCsvRecord> inputRecords,
            KernelType kernel,
            String snapshotId,
            Function<BondCsvRecord, PricingOutputRow> recordProcessor) {
        return process(inputRecords, kernel, snapshotId, recordProcessor, null);
    }

    public List<PricingOutputRow> process(
            List<BondCsvRecord> inputRecords,
            KernelType kernel,
            String snapshotId,
            Function<BondCsvRecord, PricingOutputRow> recordProcessor,
            long[] recordLatenciesNanos) {
        List<BondCsvRecord> records = List.copyOf(
                Objects.requireNonNull(inputRecords, "inputRecords must not be null"));
        Objects.requireNonNull(kernel, "kernel must not be null");
        Objects.requireNonNull(snapshotId, "snapshotId must not be null");
        Objects.requireNonNull(recordProcessor, "recordProcessor must not be null");
        if (recordLatenciesNanos != null) {
            if (config.mode() != BatchProcessingMode.SEQUENTIAL) {
                throw new IllegalArgumentException(
                        "Per-record latency measurement is supported only in sequential mode");
            }
            if (recordLatenciesNanos.length != records.size()) {
                throw new IllegalArgumentException(
                        "recordLatenciesNanos length must match the input record count");
            }
        }

        PricingOutputRow[] results = new PricingOutputRow[records.size()];
        if (config.mode() == BatchProcessingMode.SEQUENTIAL) {
            for (int index = 0; index < records.size(); index++) {
                processAt(
                        records, results, index, kernel, snapshotId, recordProcessor,
                        recordLatenciesNanos);
            }
        } else {
            processParallel(records, results, kernel, snapshotId, recordProcessor);
        }
        return List.copyOf(Arrays.asList(results));
    }

    private void processParallel(
            List<BondCsvRecord> records,
            PricingOutputRow[] results,
            KernelType kernel,
            String snapshotId,
            Function<BondCsvRecord, PricingOutputRow> recordProcessor) {
        ExecutorService executor = executorFactory.apply(config.workers());
        if (executor == null) {
            throw new IllegalStateException("executorFactory returned null");
        }
        boolean completed = false;
        try {
            CompletionService<Void> completion = new ExecutorCompletionService<>(executor);
            int maximumInFlight = Math.multiplyExact(config.workers(), 2);
            int nextStart = 0;
            int inFlight = 0;
            while (nextStart < records.size() || inFlight > 0) {
                while (nextStart < records.size() && inFlight < maximumInFlight) {
                    int chunkStart = nextStart;
                    int chunkEnd = Math.min(
                            nextStart + config.chunkSize(), records.size());
                    completion.submit(() -> {
                        for (int index = chunkStart; index < chunkEnd; index++) {
                            processAt(
                                    records,
                                    results,
                                    index,
                                    kernel,
                                    snapshotId,
                                    recordProcessor,
                                    null);
                        }
                        return null;
                    });
                    nextStart = chunkEnd;
                    inFlight++;
                }
                Future<Void> finished = completion.take();
                finished.get();
                inFlight--;
            }
            completed = true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parallel batch processing was interrupted", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException(
                    "Parallel batch worker failed unexpectedly", exception.getCause());
        } finally {
            if (completed) {
                executor.shutdown();
            } else {
                executor.shutdownNow();
            }
        }
    }

    private static void processAt(
            List<BondCsvRecord> records,
            PricingOutputRow[] results,
            int index,
            KernelType kernel,
            String snapshotId,
            Function<BondCsvRecord, PricingOutputRow> recordProcessor,
            long[] recordLatenciesNanos) {
        long startNanos = recordLatenciesNanos == null ? 0L : System.nanoTime();
        BondCsvRecord input = records.get(index);
        try {
            results[index] = Objects.requireNonNull(
                    recordProcessor.apply(input), "recordProcessor returned null");
        } catch (RuntimeException exception) {
            String message = exception.getMessage();
            results[index] = PricingOutputRow.failed(
                    input,
                    kernel,
                    snapshotId,
                    "UNEXPECTED_RECORD_ERROR",
                    message == null ? exception.getClass().getSimpleName() : message);
        } finally {
            if (recordLatenciesNanos != null) {
                recordLatenciesNanos[index] = System.nanoTime() - startNanos;
            }
        }
    }
}
