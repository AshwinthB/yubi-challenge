package com.yubi.bondengine.unit;

import com.yubi.bondengine.pricing.reference.BigDecimalMath;
import com.yubi.bondengine.pricing.reference.NonConvergenceException;
import com.yubi.bondengine.pricing.reference.NumericalRangeException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BigDecimalMathTest {
    private static final double MAXIMUM_DIFFERENCE = 1e-14;

    @Test
    void lnAndExpMatchStrictMathAcrossTwoHundredPoints() {
        BigDecimalMath decimalMath = new BigDecimalMath();
        for (int index = 0; index < 200; index++) {
            double x = 0.5 + 1.5 * index / 199.0;
            BigDecimalMath.Evaluation logarithm = decimalMath.ln(BigDecimal.valueOf(x));
            assertTrue(StrictMath.abs(logarithm.value().doubleValue() - StrictMath.log(x))
                    < MAXIMUM_DIFFERENCE, "ln mismatch at x=" + x);

            double t = -1.0 + 2.0 * index / 199.0;
            BigDecimalMath.Evaluation exponential = decimalMath.exp(BigDecimal.valueOf(t));
            assertTrue(StrictMath.abs(exponential.value().doubleValue() - StrictMath.exp(t))
                    < MAXIMUM_DIFFERENCE, "exp mismatch at t=" + t);
        }
    }

    @Test
    void evaluatesBothSupportedBoundariesAndPrintsIterationCounts() {
        BigDecimalMath decimalMath = new BigDecimalMath();
        BigDecimalMath.Evaluation lnMinimum = decimalMath.ln(new BigDecimal("0.5"));
        BigDecimalMath.Evaluation lnMaximum = decimalMath.ln(new BigDecimal("2.0"));
        BigDecimalMath.Evaluation expMinimum = decimalMath.exp(BigDecimal.ONE.negate());
        BigDecimalMath.Evaluation expMaximum = decimalMath.exp(BigDecimal.ONE);

        assertTrue(lnMinimum.iterations() <= BigDecimalMath.MAX_ITERATIONS);
        assertTrue(lnMaximum.iterations() <= BigDecimalMath.MAX_ITERATIONS);
        assertTrue(expMinimum.iterations() <= BigDecimalMath.MAX_ITERATIONS);
        assertTrue(expMaximum.iterations() <= BigDecimalMath.MAX_ITERATIONS);
        System.out.printf(
                "BigDecimalMath iterations: ln(0.5)=%d, ln(2.0)=%d, exp(-1)=%d, exp(1)=%d%n",
                lnMinimum.iterations(),
                lnMaximum.iterations(),
                expMinimum.iterations(),
                expMaximum.iterations());
    }

    @Test
    void rejectsInputsOutsideDocumentedRanges() {
        BigDecimalMath decimalMath = new BigDecimalMath();

        assertThrows(NumericalRangeException.class,
                () -> decimalMath.ln(new BigDecimal("0.499999")));
        assertThrows(NumericalRangeException.class,
                () -> decimalMath.ln(new BigDecimal("2.000001")));
        assertThrows(NumericalRangeException.class,
                () -> decimalMath.exp(new BigDecimal("-1.000001")));
        assertThrows(NumericalRangeException.class,
                () -> decimalMath.exp(new BigDecimal("1.000001")));
    }

    @Test
    void throwsWhenTheIterationLimitPreventsConvergence() {
        BigDecimalMath oneIteration = new BigDecimalMath(1);

        assertThrows(NonConvergenceException.class,
                () -> oneIteration.exp(BigDecimal.ONE));
    }
}
