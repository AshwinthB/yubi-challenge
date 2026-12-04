package com.yubi.bondengine.elasticity;

import com.yubi.bondengine.domain.DemandObservation;

import java.util.List;
import java.util.Objects;

/**
 * Fits ln(Q) = alpha + beta*ln(P) by ordinary least squares.
 *
 * <p>The estimate describes association, not causation. Constant elasticity is assumed to
 * remain useful only near the observed price range.</p>
 */
public final class LogLogOls {
    public LogLogOlsResult fit(List<DemandObservation> observations) {
        Objects.requireNonNull(observations, "observations must not be null");
        int count = observations.size();
        if (count < 3) {
            return failure(count, ElasticityRegressionStatus.INSUFFICIENT_DATA);
        }

        double[] logPrices = new double[count];
        double[] logQuantities = new double[count];
        double meanLogPrice = 0.0;
        double meanLogQuantity = 0.0;
        for (int index = 0; index < count; index++) {
            DemandObservation observation = observations.get(index);
            if (observation == null
                    || observation.pricePer100() == null
                    || observation.quantity() == null
                    || observation.pricePer100().signum() <= 0
                    || observation.quantity().signum() <= 0) {
                return failure(count, ElasticityRegressionStatus.INVALID_OBSERVATION);
            }
            logPrices[index] = StrictMath.log(observation.pricePer100().doubleValue());
            logQuantities[index] = StrictMath.log(observation.quantity().doubleValue());
            meanLogPrice += logPrices[index];
            meanLogQuantity += logQuantities[index];
        }
        meanLogPrice /= count;
        meanLogQuantity /= count;

        double covariance = 0.0;
        double priceVariance = 0.0;
        for (int index = 0; index < count; index++) {
            double priceDifference = logPrices[index] - meanLogPrice;
            covariance += priceDifference * (logQuantities[index] - meanLogQuantity);
            priceVariance += priceDifference * priceDifference;
        }
        if (!(priceVariance > 0.0)) {
            return failure(count, ElasticityRegressionStatus.ZERO_PRICE_VARIANCE);
        }

        double beta = covariance / priceVariance;
        double alpha = meanLogQuantity - beta * meanLogPrice;
        double totalSumSquares = 0.0;
        double residualSumSquares = 0.0;
        for (int index = 0; index < count; index++) {
            double responseDifference = logQuantities[index] - meanLogQuantity;
            double residual = logQuantities[index]
                    - (alpha + beta * logPrices[index]);
            totalSumSquares += responseDifference * responseDifference;
            residualSumSquares += residual * residual;
        }
        double rSquared = totalSumSquares == 0.0
                ? 0.0
                : 1.0 - residualSumSquares / totalSumSquares;
        return new LogLogOlsResult(
                alpha, beta, count, rSquared, ElasticityRegressionStatus.SUCCESS);
    }

    private static LogLogOlsResult failure(
            int count, ElasticityRegressionStatus status) {
        return new LogLogOlsResult(null, null, count, null, status);
    }
}
