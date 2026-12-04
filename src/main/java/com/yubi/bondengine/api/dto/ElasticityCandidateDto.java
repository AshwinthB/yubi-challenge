package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;

public record ElasticityCandidateDto(
        BigDecimal yield,
        BigDecimal cleanPrice,
        BigDecimal expectedQuantity,
        BigDecimal expectedProceeds) {
}
