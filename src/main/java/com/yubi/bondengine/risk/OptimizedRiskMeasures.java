package com.yubi.bondengine.risk;

/**
 * Optimized risk measures: durations are years, convexity is years squared, and DV01 is a
 * positive price-change magnitude per 100 face for a one-basis-point yield move.
 */
public record OptimizedRiskMeasures(
        double macaulayDurationYears,
        double modifiedDurationYears,
        double convexityYearsSquared,
        double dv01Per100) {

    public OptimizedRiskMeasures {
        if (dv01Per100 < 0.0) {
            throw new IllegalArgumentException("dv01Per100 must be a positive magnitude");
        }
    }
}
