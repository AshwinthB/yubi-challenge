package com.yubi.bondengine.risk;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.pricing.PricingKernelSupport;
import com.yubi.bondengine.pricing.reference.BigDecimalMath;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

/**
 * Calculates reference Macaulay duration, modified duration, convexity and DV01 per 100 face.
 * Durations are in years, convexity is in years squared, and DV01 is a positive magnitude.
 */
public final class RiskCalculator {
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal DV01_BASIS_POINT = new BigDecimal("0.0001");

    private final PricingKernelSupport support;
    private final BigDecimalMath decimalMath;

    public RiskCalculator(PricingKernelSupport support) {
        this(support, new BigDecimalMath());
    }

    public RiskCalculator(PricingKernelSupport support, BigDecimalMath decimalMath) {
        this.support = Objects.requireNonNull(support, "support must not be null");
        this.decimalMath = Objects.requireNonNull(decimalMath, "decimalMath must not be null");
    }

    public RiskMeasures calculate(PricingRequest request) {
        PricingKernelSupport.PreparedPricing input = support.prepare(request);
        BigDecimal x = input.discountBase();
        BigDecimal w = input.fractionalExponent();
        BigDecimal fractionalPower = decimalMath.exp(
                w.multiply(decimalMath.ln(x).value(), MATH_CONTEXT)).value();
        BigDecimal dirtyPrice = BigDecimal.ZERO;
        BigDecimal durationNumerator = BigDecimal.ZERO;
        BigDecimal convexityNumerator = BigDecimal.ZERO;

        BigDecimal[] cashFlows = input.periodAmounts();
        for (int index = 0; index < cashFlows.length; index++) {
            BigDecimal t = BigDecimal.valueOf(index).add(w, MATH_CONTEXT);
            BigDecimal denominator = x.pow(index, MATH_CONTEXT)
                    .multiply(fractionalPower, MATH_CONTEXT);
            BigDecimal presentValue = cashFlows[index].divide(denominator, MATH_CONTEXT);
            dirtyPrice = dirtyPrice.add(presentValue, MATH_CONTEXT);
            durationNumerator = durationNumerator.add(
                    t.multiply(presentValue, MATH_CONTEXT), MATH_CONTEXT);
            convexityNumerator = convexityNumerator.add(
                    t.multiply(t.add(ONE, MATH_CONTEXT), MATH_CONTEXT)
                            .multiply(presentValue, MATH_CONTEXT),
                    MATH_CONTEXT);
        }

        if (dirtyPrice.signum() <= 0) {
            throw new IllegalStateException("Risk measures require positive dirty present value");
        }
        BigDecimal frequency = BigDecimal.valueOf(input.effectivePeriodFrequency());
        BigDecimal macaulay = durationNumerator.divide(dirtyPrice, MATH_CONTEXT)
                .divide(frequency, MATH_CONTEXT);
        BigDecimal modified = macaulay.divide(x, MATH_CONTEXT);
        BigDecimal convexityDenominator = frequency.pow(2, MATH_CONTEXT)
                .multiply(x.pow(2, MATH_CONTEXT), MATH_CONTEXT)
                .multiply(dirtyPrice, MATH_CONTEXT);
        BigDecimal convexity = convexityNumerator.divide(
                convexityDenominator, MATH_CONTEXT);
        BigDecimal dv01 = modified.abs().multiply(dirtyPrice, MATH_CONTEXT)
                .multiply(DV01_BASIS_POINT, MATH_CONTEXT);
        return new RiskMeasures(macaulay, modified, convexity, dv01);
    }
}
