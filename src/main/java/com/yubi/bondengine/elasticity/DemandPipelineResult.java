package com.yubi.bondengine.elasticity;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Candidate yield, clean price per 100, total currency-unit demand and proceeds.
 */
public record DemandPipelineResult(
        BigDecimal candidateYield,
        BigDecimal cleanPricePer100,
        BigDecimal expectedQuantity,
        BigDecimal expectedProceeds,
        String marketSnapshotId) {

    public DemandPipelineResult {
        Objects.requireNonNull(candidateYield, "candidateYield must not be null");
        Objects.requireNonNull(cleanPricePer100, "cleanPricePer100 must not be null");
        Objects.requireNonNull(expectedQuantity, "expectedQuantity must not be null");
        Objects.requireNonNull(expectedProceeds, "expectedProceeds must not be null");
        if (marketSnapshotId == null || marketSnapshotId.isBlank()) {
            throw new IllegalArgumentException("marketSnapshotId must not be blank");
        }
    }
}
