package com.yubi.bondengine.elasticity;

import com.yubi.bondengine.domain.DemandObservation;

public final class ArcElasticityCalculator {
    public ArcElasticityResult calculate(
            DemandObservation first, DemandObservation second) {
        if (first == null || second == null
                || first.pricePer100() == null || second.pricePer100() == null
                || first.quantity() == null || second.quantity() == null
                || first.pricePer100().signum() <= 0 || second.pricePer100().signum() <= 0
                || first.quantity().signum() <= 0 || second.quantity().signum() <= 0) {
            return new ArcElasticityResult(null, ArcElasticityStatus.INVALID_OBSERVATION);
        }
        if (first.pricePer100().compareTo(second.pricePer100()) == 0) {
            return new ArcElasticityResult(null, ArcElasticityStatus.UNDEFINED_ELASTICITY);
        }

        double firstPrice = first.pricePer100().doubleValue();
        double secondPrice = second.pricePer100().doubleValue();
        double firstQuantity = first.quantity().doubleValue();
        double secondQuantity = second.quantity().doubleValue();
        double quantityChange = (secondQuantity - firstQuantity)
                / ((firstQuantity + secondQuantity) / 2.0);
        double priceChange = (secondPrice - firstPrice)
                / ((firstPrice + secondPrice) / 2.0);
        return new ArcElasticityResult(
                quantityChange / priceChange, ArcElasticityStatus.SUCCESS);
    }
}
