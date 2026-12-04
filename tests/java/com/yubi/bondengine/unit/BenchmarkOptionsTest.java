package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.BenchmarkOptions;
import com.yubi.bondengine.domain.KernelType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BenchmarkOptionsTest {
    @Test
    void parsesRecordCountsWorkersAndBothKernels() {
        BenchmarkOptions options = BenchmarkOptions.parse(new String[] {
                "benchmark",
                "--records",
                "1000,10000",
                "--workers",
                "1,2,4,8",
                "--kernel",
                "OPTIMIZED|REFERENCE"
        });

        assertEquals(List.of(1000, 10000), options.recordCounts());
        assertEquals(List.of(1, 2, 4, 8), options.workerCounts());
        assertEquals(List.of(KernelType.OPTIMIZED, KernelType.REFERENCE), options.kernels());
        assertTrue(!options.appendResults());
    }

    @Test
    void rejectsNonPositiveRecordCounts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> BenchmarkOptions.parse(new String[] {
                        "benchmark",
                        "--records=0",
                        "--workers=1",
                        "--kernel=REFERENCE"
                }));
    }
}
