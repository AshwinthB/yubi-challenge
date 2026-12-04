package com.yubi.bondengine.domain;

import java.math.BigDecimal;

/**
 * Uncomputed financial outputs remain null rather than being represented as zero.
 */
public record PricingResult(
        String bondId,
        PricingStatus status,
        BigDecimal cleanPricePer100,
        BigDecimal dirtyPricePer100,
        BigDecimal accruedPer100,
        BigDecimal yield,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal convexity,
        BigDecimal dv01Per100,
        String errorCode,
        String errorMessage) {
}
