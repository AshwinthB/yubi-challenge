package com.yubi.bondengine.pricing.optimized;

import com.yubi.bondengine.pricing.PricingKernelSupport;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

final class OptimizedPrecisionArithmetic {
    private static final MathContext MATH_CONTEXT = new MathContext(80, RoundingMode.HALF_EVEN);
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal SERIES_TOLERANCE = new BigDecimal("1e-75");
    private static final BigDecimal MAXIMUM_REDUCED_EXPONENT = new BigDecimal("0.125");
    private static final int LOG_ROOT_REDUCTIONS = 8;
    private static final int MAX_ITERATIONS = 1000;

    BigDecimal price(PricingKernelSupport.PreparedPricing input) {
        BigDecimal logarithm = logarithm(input.discountBase());
        BigDecimal exponent = input.fractionalExponent()
                .multiply(logarithm, MATH_CONTEXT)
                .negate();
        BigDecimal discountFactor = exponential(exponent);
        BigDecimal dirtyPrice = BigDecimal.ZERO;

        for (BigDecimal cashFlow : input.periodAmounts()) {
            dirtyPrice = dirtyPrice.add(
                    cashFlow.multiply(discountFactor, MATH_CONTEXT), MATH_CONTEXT);
            discountFactor = discountFactor.divide(input.discountBase(), MATH_CONTEXT);
        }
        return dirtyPrice;
    }

    private static BigDecimal logarithm(BigDecimal value) {
        if (value.signum() <= 0) {
            throw new ArithmeticException("logarithm input must be positive");
        }

        BigDecimal reduced = value;
        for (int index = 0; index < LOG_ROOT_REDUCTIONS; index++) {
            reduced = reduced.sqrt(MATH_CONTEXT);
        }

        BigDecimal offset = reduced.subtract(ONE, MATH_CONTEXT);
        BigDecimal power = offset;
        BigDecimal sum = BigDecimal.ZERO;
        for (int index = 1; index <= MAX_ITERATIONS; index++) {
            BigDecimal term = power.divide(BigDecimal.valueOf(index), MATH_CONTEXT);
            if (index % 2 == 0) {
                term = term.negate();
            }
            sum = sum.add(term, MATH_CONTEXT);
            if (term.abs().compareTo(SERIES_TOLERANCE) < 0) {
                return sum.multiply(BigDecimal.valueOf(1L << LOG_ROOT_REDUCTIONS), MATH_CONTEXT);
            }
            power = power.multiply(offset, MATH_CONTEXT);
        }
        throw new ArithmeticException("optimized logarithm did not converge");
    }

    private static BigDecimal exponential(BigDecimal value) {
        BigDecimal reduced = value;
        int squarings = 0;
        while (reduced.abs().compareTo(MAXIMUM_REDUCED_EXPONENT) > 0) {
            reduced = reduced.divide(TWO, MATH_CONTEXT);
            squarings++;
            if (squarings > MAX_ITERATIONS) {
                throw new ArithmeticException("optimized exponential range reduction failed");
            }
        }

        BigDecimal sum = ONE;
        BigDecimal term = ONE;
        for (int index = 1; index <= MAX_ITERATIONS; index++) {
            term = term.multiply(reduced, MATH_CONTEXT)
                    .divide(BigDecimal.valueOf(index), MATH_CONTEXT);
            sum = sum.add(term, MATH_CONTEXT);
            if (term.abs().compareTo(SERIES_TOLERANCE) < 0) {
                for (int square = 0; square < squarings; square++) {
                    sum = sum.multiply(sum, MATH_CONTEXT);
                }
                return sum;
            }
        }
        throw new ArithmeticException("optimized exponential did not converge");
    }
}
