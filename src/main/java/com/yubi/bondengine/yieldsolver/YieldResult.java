package com.yubi.bondengine.yieldsolver;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Result of solving yield from a market clean price. A yield is present only on success.
 */
public record YieldResult(
        BigDecimal yield,
        YieldSolveStatus status,
        int iterations,
        BigDecimal optimizedResidual,
        BigDecimal referencePrice,
        BigDecimal referenceResidual) {

    public YieldResult {
        Objects.requireNonNull(status, "status must not be null");
        if (iterations < 0) {
            throw new IllegalArgumentException("iterations must not be negative");
        }
        if ((status == YieldSolveStatus.SUCCESS) != (yield != null)) {
            throw new IllegalArgumentException("yield must be present only for a successful solve");
        }
    }
}
