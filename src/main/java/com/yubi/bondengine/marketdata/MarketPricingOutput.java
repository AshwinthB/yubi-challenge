package com.yubi.bondengine.marketdata;

import com.yubi.bondengine.domain.PricingResult;

import java.util.Objects;

/**
 * Pricing output envelope that identifies the deterministic market snapshot used for the row.
 */
public record MarketPricingOutput(PricingResult pricingResult, String marketSnapshotId) {
    public MarketPricingOutput {
        Objects.requireNonNull(pricingResult, "pricingResult must not be null");
        if (marketSnapshotId == null || marketSnapshotId.isBlank()) {
            throw new IllegalArgumentException("marketSnapshotId must not be blank");
        }
    }
}
