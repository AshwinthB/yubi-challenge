package com.yubi.bondengine.risk;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.pricing.PricingKernelSupport;

import java.util.Objects;

/**
 * Primitive-double risk calculations for batch use. Durations are in years, convexity is in
 * years squared, and DV01 is a positive magnitude per 100 face.
 */
public final class OptimizedRiskCalculator {
    private static final double DV01_BASIS_POINT = 0.0001;

    private final PricingKernelSupport support;

    public OptimizedRiskCalculator(PricingKernelSupport support) {
        this.support = Objects.requireNonNull(support, "support must not be null");
    }

    public OptimizedRiskMeasures calculate(PricingRequest request) {
        PricingKernelSupport.OptimizedPricingInput input = support.prepareOptimized(request);
        double x = input.discountBase();
        double w = input.fractionalExponent();
        double discountFactor = StrictMath.pow(x, -w);
        double[] cashFlows = input.periodAmounts();
        double dirtyPrice = 0.0;
        double durationNumerator = 0.0;
        double convexityNumerator = 0.0;

        for (int index = 0; index < cashFlows.length; index++) {
            double t = index + w;
            double presentValue = cashFlows[index] * discountFactor;
            dirtyPrice += presentValue;
            durationNumerator += t * presentValue;
            convexityNumerator += t * (t + 1.0) * presentValue;
            discountFactor /= x;
        }

        if (!(dirtyPrice > 0.0)) {
            throw new IllegalStateException("Risk measures require positive dirty present value");
        }
        double frequency = input.effectivePeriodFrequency();
        double macaulay = (durationNumerator / dirtyPrice) / frequency;
        double modified = macaulay / x;
        double convexity = convexityNumerator
                / (frequency * frequency * x * x * dirtyPrice);
        double dv01 = StrictMath.abs(modified * dirtyPrice * DV01_BASIS_POINT);
        return new OptimizedRiskMeasures(macaulay, modified, convexity, dv01);
    }
}
