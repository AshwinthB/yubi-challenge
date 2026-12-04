package com.yubi.bondengine.marketdata;

import java.time.Instant;
import java.util.Objects;

/**
 * Deterministic market-data valuation settings supplied by the application boundary.
 */
public record MarketDataConfig(
        Instant valuationTimestamp,
        long maxAgeHours,
        String snapshotId) {

    public MarketDataConfig {
        Objects.requireNonNull(valuationTimestamp, "valuationTimestamp must not be null");
        if (maxAgeHours < 0) {
            throw new IllegalArgumentException("maxAgeHours must not be negative");
        }
        if (snapshotId == null || snapshotId.isBlank()) {
            throw new IllegalArgumentException("snapshotId must not be blank");
        }
    }
}
