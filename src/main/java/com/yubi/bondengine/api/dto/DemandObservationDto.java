package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;

public record DemandObservationDto(
        String issueId,
        BigDecimal pricePer100,
        BigDecimal yield,
        BigDecimal quantity,
        String observationId,
        String dataType) {
}
