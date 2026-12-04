package com.yubi.bondengine.pricing.optimized;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.pricing.PricingFailureException;
import com.yubi.bondengine.pricing.PricingKernel;
import com.yubi.bondengine.pricing.PricingKernelSupport;

import java.util.Objects;

public final class OptimizedKernel implements PricingKernel {
    private static final double PRECISION_FALLBACK_THRESHOLD = 100_000.0;

    private final PricingKernelSupport support;
    private final OptimizedPrecisionArithmetic precisionArithmetic =
            new OptimizedPrecisionArithmetic();

    public OptimizedKernel(PricingKernelSupport support) {
        this.support = Objects.requireNonNull(support, "support must not be null");
    }

    @Override
    public PricingResult price(PricingRequest request) {
        PricingKernelSupport.OptimizedPricingInput input;
        try {
            input = support.prepareOptimized(request);
        } catch (PricingFailureException exception) {
            return support.failure(request, exception);
        }

        double x = input.discountBase();
        double[] cashFlows = input.periodAmounts();
        double discountFactor = StrictMath.pow(x, -input.fractionalExponent());
        double dirtyPrice = 0.0;
        for (int index = 0; index < cashFlows.length; index++) {
            dirtyPrice += cashFlows[index] * discountFactor;
            discountFactor /= x;
        }
        if (StrictMath.abs(dirtyPrice) >= PRECISION_FALLBACK_THRESHOLD
                || input.preparedPricing().fractionalExponent().signum() < 0) {
            return support.optimizedSuccess(
                    input, precisionArithmetic.price(input.preparedPricing()));
        }
        return support.optimizedSuccess(input, dirtyPrice);
    }
}
