package com.yubi.bondengine.pricing.reference;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.pricing.PricingFailureException;
import com.yubi.bondengine.pricing.PricingKernel;
import com.yubi.bondengine.pricing.PricingKernelSupport;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

public final class ReferenceKernel implements PricingKernel {
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;

    private final PricingKernelSupport support;
    private final BigDecimalMath decimalMath;

    public ReferenceKernel(PricingKernelSupport support) {
        this(support, new BigDecimalMath());
    }

    public ReferenceKernel(PricingKernelSupport support, BigDecimalMath decimalMath) {
        this.support = Objects.requireNonNull(support, "support must not be null");
        this.decimalMath = Objects.requireNonNull(decimalMath, "decimalMath must not be null");
    }

    @Override
    public PricingResult price(PricingRequest request) {
        PricingKernelSupport.PreparedPricing input;
        try {
            input = support.prepare(request);
        } catch (PricingFailureException exception) {
            return support.failure(request, exception);
        }

        BigDecimal logarithm = decimalMath.ln(input.discountBase()).value();
        BigDecimal exponent = input.fractionalExponent().multiply(logarithm, MATH_CONTEXT);
        BigDecimal fractionalPower = decimalMath.exp(exponent).value();

        BigDecimal dirtyPrice = BigDecimal.ZERO;
        for (int index = 0; index < input.periodAmounts().length; index++) {
            BigDecimal integerPower = input.discountBase().pow(index, MATH_CONTEXT);
            BigDecimal denominator = integerPower.multiply(fractionalPower, MATH_CONTEXT);
            BigDecimal presentValue = input.periodAmounts()[index]
                    .divide(denominator, MATH_CONTEXT);
            dirtyPrice = dirtyPrice.add(presentValue, MATH_CONTEXT);
        }
        return support.success(
                input.bondId(), input.yieldValue(), dirtyPrice, input.accruedInterest());
    }
}
