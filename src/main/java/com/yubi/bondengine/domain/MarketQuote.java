package com.yubi.bondengine.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record MarketQuote(
        String bondId,
        BigDecimal cleanPricePer100,
        BigDecimal yield,
        Instant timestamp,
        String sourceId,
        String currency) {
}
