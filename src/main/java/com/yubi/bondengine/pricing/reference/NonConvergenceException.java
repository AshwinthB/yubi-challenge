package com.yubi.bondengine.pricing.reference;

public final class NonConvergenceException extends ArithmeticException {
    public NonConvergenceException(String functionName, int maximumIterations) {
        super(functionName + " did not converge within " + maximumIterations + " iterations");
    }
}
