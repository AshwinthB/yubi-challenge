package com.yubi.bondengine.io;

import com.yubi.bondengine.batch.BenchmarkMachineInfo;
import com.yubi.bondengine.batch.BenchmarkResult;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;

public final class BenchmarkResultsCsvWriter {
    public static final List<String> HEADERS = List.of(
            "records",
            "mode",
            "workers",
            "kernel",
            "total_ms",
            "records_per_second",
            "p50_latency_ns",
            "p95_latency_ns",
            "p99_latency_ns",
            "approx_peak_used_heap_bytes",
            "jvm_version",
            "os_name",
            "os_version",
            "os_architecture",
            "available_processors",
            "max_heap_bytes",
            "file_io_excluded");

    private final CsvWriter csvWriter;

    public BenchmarkResultsCsvWriter() {
        this(new CsvWriter());
    }

    public BenchmarkResultsCsvWriter(CsvWriter csvWriter) {
        this.csvWriter = csvWriter;
    }

    public void write(
            Path output,
            List<BenchmarkResult> results,
            BenchmarkMachineInfo machine,
            boolean append) throws IOException {
        StringWriter contents = new StringWriter();
        csvWriter.write(contents, HEADERS, results.stream()
                .map(result -> row(result, machine))
                .toList());
        byte[] bytes = contents.toString().getBytes(StandardCharsets.UTF_8);
        Files.createDirectories(output.toAbsolutePath().getParent());
        if (append && Files.exists(output) && Files.size(output) > 0) {
            int headerLength = (String.join(",", HEADERS) + "\r\n")
                    .getBytes(StandardCharsets.UTF_8).length;
            Files.write(
                    output,
                    java.util.Arrays.copyOfRange(bytes, headerLength, bytes.length),
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND);
        } else {
            Files.write(
                    output,
                    bytes,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING);
        }
    }

    private static List<String> row(BenchmarkResult result, BenchmarkMachineInfo machine) {
        return List.of(
                Integer.toString(result.records()),
                result.mode().name(),
                Integer.toString(result.workers()),
                result.kernel().name(),
                String.format(Locale.ROOT, "%.3f", result.totalMillis()),
                String.format(Locale.ROOT, "%.3f", result.recordsPerSecond()),
                percentile(result, result.p50LatencyNanos()),
                percentile(result, result.p95LatencyNanos()),
                percentile(result, result.p99LatencyNanos()),
                Long.toString(result.approximatePeakUsedHeapBytes()),
                machine.jvmVersion(),
                machine.osName(),
                machine.osVersion(),
                machine.osArchitecture(),
                Integer.toString(machine.availableProcessors()),
                Long.toString(machine.maxHeapBytes()),
                "true");
    }

    private static String percentile(BenchmarkResult result, long value) {
        return result.mode().name().equals("SEQUENTIAL") ? Long.toString(value) : "";
    }
}
