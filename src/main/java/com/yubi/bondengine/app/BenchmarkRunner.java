package com.yubi.bondengine.app;

import com.yubi.bondengine.batch.BatchProcessingConfig;
import com.yubi.bondengine.batch.BatchProcessingMode;
import com.yubi.bondengine.batch.BatchPricingResult;
import com.yubi.bondengine.batch.BenchmarkMachineInfo;
import com.yubi.bondengine.batch.BenchmarkOptions;
import com.yubi.bondengine.batch.BenchmarkResult;
import com.yubi.bondengine.batch.PricingBatchProcessor;
import com.yubi.bondengine.batch.SyntheticBondGenerator;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.io.BenchmarkResultsCsvWriter;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.validation.ValidationService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
@ConditionalOnProperty(name = "bond-engine.mode", havingValue = "batch", matchIfMissing = true)
public final class BenchmarkRunner implements ApplicationRunner {
    private static final int WARM_UP_RECORDS = 10_000;
    private static final long HEAP_SAMPLE_INTERVAL_MILLIS = 10L;
    private static final Path OUTPUT = Path.of("output", "benchmark_results.csv");
    private static final Path TEXT_OUTPUT = Path.of("output", "benchmark_output.txt");

    private final PricingBatchProcessor pricingBatchProcessor;
    private final ValidationService validationService;
    private final BatchProcessingConfig defaultConfig;

    public BenchmarkRunner(
            PricingBatchProcessor pricingBatchProcessor,
            ValidationService validationService,
            BatchProcessingConfig defaultConfig) {
        this.pricingBatchProcessor = pricingBatchProcessor;
        this.validationService = validationService;
        this.defaultConfig = defaultConfig;
    }

    @Override
    public void run(ApplicationArguments arguments) throws IOException {
        String[] sourceArguments = arguments.getSourceArgs();
        if (sourceArguments.length == 0
                || !"benchmark".equalsIgnoreCase(sourceArguments[0])) {
            return;
        }

        BenchmarkOptions options = BenchmarkOptions.parse(sourceArguments);
        BenchmarkMachineInfo machine = BenchmarkMachineInfo.current();
        SyntheticBondGenerator generator = new SyntheticBondGenerator();
        List<BenchmarkResult> results = new ArrayList<>();
        StringBuilder report = new StringBuilder();

        reportLine(report, String.format(
                Locale.ROOT,
                "Machine: JVM=%s OS=%s %s arch=%s availableProcessors=%d maxHeapBytes=%d",
                machine.jvmVersion(),
                machine.osName(),
                machine.osVersion(),
                machine.osArchitecture(),
                machine.availableProcessors(),
                machine.maxHeapBytes()));
        reportLine(
                report,
                "Timing excludes synthetic-data generation and file I/O. "
                        + "Approximate peak used heap is sampled from Runtime every "
                        + HEAP_SAMPLE_INTERVAL_MILLIS + " ms.");
        reportLine(report, "Synthetic data seed=" + SyntheticBondGenerator.SEED);

        int recordsToGenerate = Math.max(
                WARM_UP_RECORDS,
                options.recordCounts().stream().mapToInt(Integer::intValue).max().orElseThrow());
        for (KernelType kernel : options.kernels()) {
            List<BondCsvRecord> generated =
                    generator.generate(recordsToGenerate, kernel, validationService);
            List<BondCsvRecord> warmUpRecords =
                    generated.subList(0, WARM_UP_RECORDS);
            reportLine(
                    report,
                    String.format(
                            Locale.ROOT,
                            "Warm-up: records=%d kernel=%s mode=SEQUENTIAL (untimed)",
                            WARM_UP_RECORDS,
                            kernel));
            pricingBatchProcessor.process(
                    warmUpRecords,
                    kernel,
                    new BatchProcessingConfig(
                            BatchProcessingMode.SEQUENTIAL, 1, defaultConfig.chunkSize()),
                    null);

            for (int recordCount : options.recordCounts()) {
                List<BondCsvRecord> records =
                        generated.subList(0, recordCount);
                results.add(measure(
                        records, recordCount, kernel, BatchProcessingMode.SEQUENTIAL, 1, machine));
                for (int workers : options.workerCounts()) {
                    results.add(measure(
                            records,
                            recordCount,
                            kernel,
                            BatchProcessingMode.PARALLEL,
                            workers,
                            machine));
                }
            }
        }

        new BenchmarkResultsCsvWriter().write(
                OUTPUT, results, machine, options.appendResults());
        for (BenchmarkResult result : results) {
            reportLine(
                    report,
                    String.format(
                            Locale.ROOT,
                            "Benchmark: records=%d mode=%s workers=%d kernel=%s total_ms=%.3f "
                                    + "records_per_second=%.3f p50_latency_ns=%s "
                                    + "p95_latency_ns=%s p99_latency_ns=%s "
                                    + "approx_peak_used_heap_bytes=%d",
                            result.records(),
                            result.mode(),
                            result.workers(),
                            result.kernel(),
                            result.totalMillis(),
                            result.recordsPerSecond(),
                            latency(result.p50LatencyNanos(), result.mode()),
                            latency(result.p95LatencyNanos(), result.mode()),
                            latency(result.p99LatencyNanos(), result.mode()),
                            result.approximatePeakUsedHeapBytes()));
        }
        reportLine(report, "Benchmark results CSV: " + OUTPUT);
        if (options.appendResults()) {
            Files.writeString(
                    TEXT_OUTPUT,
                    report.toString(),
                    StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.WRITE,
                    java.nio.file.StandardOpenOption.APPEND);
        } else {
            Files.writeString(
                    TEXT_OUTPUT,
                    report.toString(),
                    StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.WRITE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
        }
        System.out.println("Benchmark output text: " + TEXT_OUTPUT);
    }

    private BenchmarkResult measure(
            List<BondCsvRecord> records,
            int recordCount,
            KernelType kernel,
            BatchProcessingMode mode,
            int workers,
            BenchmarkMachineInfo machine) {
        long[] latencies = mode == BatchProcessingMode.SEQUENTIAL
                ? new long[recordCount]
                : null;
        AtomicLong approximatePeakHeap = new AtomicLong(machine.usedHeapBytes());
        ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor(
                daemonThreadFactory());
        sampler.scheduleAtFixedRate(
                () -> approximatePeakHeap.accumulateAndGet(
                        machine.usedHeapBytes(), Math::max),
                0,
                HEAP_SAMPLE_INTERVAL_MILLIS,
                TimeUnit.MILLISECONDS);

        long elapsedNanos;
        try {
            long startNanos = System.nanoTime();
            BatchPricingResult result = pricingBatchProcessor.process(
                    records,
                    kernel,
                    new BatchProcessingConfig(mode, workers, defaultConfig.chunkSize()),
                    latencies);
            elapsedNanos = System.nanoTime() - startNanos;
            if (result.outputRows().size() != recordCount) {
                throw new IllegalStateException(
                        "Benchmark output count did not match generated input count");
            }
        } finally {
            sampler.shutdownNow();
        }
        approximatePeakHeap.accumulateAndGet(machine.usedHeapBytes(), Math::max);

        long p50 = 0;
        long p95 = 0;
        long p99 = 0;
        if (latencies != null) {
            Arrays.sort(latencies);
            p50 = percentile(latencies, 0.50);
            p95 = percentile(latencies, 0.95);
            p99 = percentile(latencies, 0.99);
        }
        return new BenchmarkResult(
                recordCount,
                mode,
                workers,
                kernel,
                elapsedNanos,
                recordCount * 1_000_000_000.0 / elapsedNanos,
                p50,
                p95,
                p99,
                approximatePeakHeap.get());
    }

    private static long percentile(long[] sortedLatencies, double percentile) {
        int index = Math.max(
                0,
                (int) Math.ceil(percentile * sortedLatencies.length) - 1);
        return sortedLatencies[index];
    }

    private static String latency(long value, BatchProcessingMode mode) {
        return mode == BatchProcessingMode.SEQUENTIAL ? Long.toString(value) : "n/a";
    }

    private static void reportLine(StringBuilder report, String line) {
        System.out.println(line);
        report.append(line).append(System.lineSeparator());
    }

    private static ThreadFactory daemonThreadFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "benchmark-heap-sampler");
            thread.setDaemon(true);
            return thread;
        };
    }
}
