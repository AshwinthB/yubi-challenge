package com.yubi.bondengine.elasticity;

import java.util.Objects;

/**
 * Log-log regression coefficients; beta is price elasticity and rSquared is in [0, 1].
 */
public record LogLogOlsResult(
        Double alpha,
        Double beta,
        int n,
        Double rSquared,
        ElasticityRegressionStatus status) {

    public LogLogOlsResult {
        Objects.requireNonNull(status, "status must not be null");
        if (n < 0) {
            throw new IllegalArgumentException("n must not be negative");
        }
        boolean success = status == ElasticityRegressionStatus.SUCCESS;
        if (success != (alpha != null && beta != null && rSquared != null)) {
            throw new IllegalArgumentException(
                    "Regression values must be present only for a successful fit");
        }
    }
}
