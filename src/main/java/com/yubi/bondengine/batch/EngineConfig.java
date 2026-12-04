package com.yubi.bondengine.batch;

import java.util.Objects;

public record EngineConfig(ExecutionMode mode, int zeroCompoundingFrequency) {
    public EngineConfig {
        Objects.requireNonNull(mode, "mode must not be null");
        if (zeroCompoundingFrequency != 1
                && zeroCompoundingFrequency != 2
                && zeroCompoundingFrequency != 4) {
            throw new IllegalArgumentException(
                    "zeroCompoundingFrequency must be 1, 2, or 4");
        }
    }
}
