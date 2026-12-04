package com.yubi.bondengine.pricing.reference;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;

public final class BigDecimalMath {
    public static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;
    public static final int MAX_ITERATIONS = 200;
    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal LN_MINIMUM = new BigDecimal("0.5");
    private static final BigDecimal LN_MAXIMUM = new BigDecimal("2.0");
    private static final BigDecimal MAXIMUM_EXPONENT_MAGNITUDE = BigDecimal.ONE;
    private static final BigDecimal TERM_TOLERANCE = new BigDecimal("1e-34");

    private final int maximumIterations;

    public BigDecimalMath() {
        this(MAX_ITERATIONS);
    }

    public BigDecimalMath(int maximumIterations) {
        if (maximumIterations < 1 || maximumIterations > MAX_ITERATIONS) {
            throw new IllegalArgumentException(
                    "maximumIterations must be between 1 and " + MAX_ITERATIONS);
        }
        this.maximumIterations = maximumIterations;
    }

    public Evaluation ln(BigDecimal value) {
        Objects.requireNonNull(value, "value must not be null");
        if (value.compareTo(LN_MINIMUM) < 0 || value.compareTo(LN_MAXIMUM) > 0) {
            throw new NumericalRangeException("ln input must be within [0.5, 2.0]");
        }

        BigDecimal z = value.subtract(ONE, MATH_CONTEXT)
                .divide(value.add(ONE, MATH_CONTEXT), MATH_CONTEXT);
        BigDecimal zSquared = z.multiply(z, MATH_CONTEXT);
        BigDecimal power = z;
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal previousMagnitude = null;

        for (int iteration = 0; iteration < maximumIterations; iteration++) {
            int oddDenominator = 2 * iteration + 1;
            BigDecimal term = power.divide(BigDecimal.valueOf(oddDenominator), MATH_CONTEXT);
            BigDecimal magnitude = term.abs();
            if (magnitude.compareTo(TERM_TOLERANCE) < 0) {
                return new Evaluation(sum.multiply(TWO, MATH_CONTEXT), iteration + 1);
            }
            if (previousMagnitude != null && magnitude.compareTo(previousMagnitude) >= 0) {
                throw new NonConvergenceException("ln term sequence stagnated", maximumIterations);
            }
            sum = sum.add(term, MATH_CONTEXT);
            previousMagnitude = magnitude;
            power = power.multiply(zSquared, MATH_CONTEXT);
        }
        throw new NonConvergenceException("ln", maximumIterations);
    }

    public Evaluation exp(BigDecimal value) {
        Objects.requireNonNull(value, "value must not be null");
        if (value.abs().compareTo(MAXIMUM_EXPONENT_MAGNITUDE) > 0) {
            throw new NumericalRangeException("exp input must be within [-1, 1]");
        }

        BigDecimal sum = ONE;
        BigDecimal term = ONE;
        BigDecimal previousMagnitude = null;
        for (int iteration = 1; iteration <= maximumIterations; iteration++) {
            term = term.multiply(value, MATH_CONTEXT)
                    .divide(BigDecimal.valueOf(iteration), MATH_CONTEXT);
            BigDecimal magnitude = term.abs();
            if (magnitude.compareTo(TERM_TOLERANCE) < 0) {
                return new Evaluation(sum, iteration);
            }
            if (iteration > 1 && previousMagnitude != null
                    && magnitude.compareTo(previousMagnitude) >= 0) {
                throw new NonConvergenceException("exp term sequence stagnated", maximumIterations);
            }
            sum = sum.add(term, MATH_CONTEXT);
            previousMagnitude = magnitude;
        }
        throw new NonConvergenceException("exp", maximumIterations);
    }

    public record Evaluation(BigDecimal value, int iterations) {
        public Evaluation {
            Objects.requireNonNull(value, "value must not be null");
            if (iterations < 0) {
                throw new IllegalArgumentException("iterations must not be negative");
            }
        }
    }
}
