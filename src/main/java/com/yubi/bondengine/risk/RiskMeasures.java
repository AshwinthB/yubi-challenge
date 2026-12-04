package com.yubi.bondengine.risk;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Reference risk measures: durations are years, convexity is years squared, and DV01 is a
 * positive price-change magnitude per 100 face for a one-basis-point yield move.
 */
public record RiskMeasures(
        BigDecimal macaulayDurationYears,
        BigDecimal modifiedDurationYears,
        BigDecimal convexityYearsSquared,
        BigDecimal dv01Per100) {

    public RiskMeasures {
        Objects.requireNonNull(macaulayDurationYears, "macaulayDurationYears must not be null");
        Objects.requireNonNull(modifiedDurationYears, "modifiedDurationYears must not be null");
        Objects.requireNonNull(convexityYearsSquared, "convexityYearsSquared must not be null");
        Objects.requireNonNull(dv01Per100, "dv01Per100 must not be null");
        if (dv01Per100.signum() < 0) {
            throw new IllegalArgumentException("dv01Per100 must be a positive magnitude");
        }
    }
}
