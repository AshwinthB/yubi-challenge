package com.yubi.bondengine.batch;

import java.util.Objects;

public record BatchProcessingConfig(
        BatchProcessingMode mode,
        int workers,
        int chunkSize) {

    public BatchProcessingConfig {
        Objects.requireNonNull(mode, "mode must not be null");
        if (workers < 1) {
            throw new IllegalArgumentException("workers must be at least 1");
        }
        if (chunkSize < 1) {
            throw new IllegalArgumentException("chunkSize must be at least 1");
        }
    }

    public static BatchProcessingConfig sequentialDefaults() {
        return new BatchProcessingConfig(
                BatchProcessingMode.SEQUENTIAL,
                Runtime.getRuntime().availableProcessors(),
                1000);
    }
}
