package com.yubi.bondengine.marketdata;

import com.yubi.bondengine.domain.MarketQuote;

import java.util.Objects;

public record MarketQuoteAssessment(
        MarketQuote quote,
        MarketQuoteStatus status,
        String errorMessage) {

    public MarketQuoteAssessment {
        Objects.requireNonNull(quote, "quote must not be null");
        Objects.requireNonNull(status, "status must not be null");
        if (status == MarketQuoteStatus.OK && errorMessage != null) {
            throw new IllegalArgumentException("OK quote must not have an error message");
        }
        if (status != MarketQuoteStatus.OK && (errorMessage == null || errorMessage.isBlank())) {
            throw new IllegalArgumentException("Failed quote must have an error message");
        }
    }
}
