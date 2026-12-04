package com.yubi.bondengine.domain;

import java.math.BigDecimal;

public record DemandObservation(
        String issueId,
        BigDecimal pricePer100,
        BigDecimal yield,
        BigDecimal quantity,
        String observationId) {
}
