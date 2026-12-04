package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;

public record BenchmarkResult(
        int records,
        BatchProcessingMode mode,
        int workers,
        KernelType kernel,
        long totalNanos,
        double recordsPerSecond,
        long p50LatencyNanos,
        long p95LatencyNanos,
        long p99LatencyNanos,
        long approximatePeakUsedHeapBytes) {

    public BenchmarkResult {
        if (records < 1 || workers < 1 || totalNanos < 1) {
            throw new IllegalArgumentException(
                    "Benchmark record count, workers and elapsed time must be positive");
        }
        if (mode == null || kernel == null || recordsPerSecond < 0.0) {
            throw new IllegalArgumentException("Benchmark result values must be valid");
        }
        if (mode == BatchProcessingMode.PARALLEL
                && (p50LatencyNanos != 0 || p95LatencyNanos != 0 || p99LatencyNanos != 0)) {
            throw new IllegalArgumentException(
                    "Per-record latency percentiles are available only in sequential mode");
        }
    }

    public double totalMillis() {
        return totalNanos / 1_000_000.0;
    }
}
