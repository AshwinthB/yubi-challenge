package com.yubi.bondengine.marketdata;

import com.yubi.bondengine.domain.MarketQuote;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable quote collection assessed against a configured valuation timestamp, never the clock.
 * A quote exactly maxAgeHours old is accepted; only older quotes are stale.
 */
public final class MarketDataSnapshot {
    private final MarketDataConfig config;
    private final Map<String, List<MarketQuote>> quotesByBondId;

    public MarketDataSnapshot(List<MarketQuote> quotes, MarketDataConfig config) {
        Objects.requireNonNull(quotes, "quotes must not be null");
        this.config = Objects.requireNonNull(config, "config must not be null");
        Map<String, List<MarketQuote>> grouped = new HashMap<>();
        for (MarketQuote quote : quotes) {
            Objects.requireNonNull(quote, "quote must not be null");
            if (quote.bondId() == null || quote.bondId().isBlank()) {
                throw new IllegalArgumentException("quote bondId must not be blank");
            }
            grouped.computeIfAbsent(quote.bondId(), ignored -> new ArrayList<>()).add(quote);
        }
        Map<String, List<MarketQuote>> immutable = new HashMap<>();
        grouped.forEach((bondId, matches) -> immutable.put(bondId, List.copyOf(matches)));
        quotesByBondId = Map.copyOf(immutable);
    }

    public String snapshotId() {
        return config.snapshotId();
    }

    public List<MarketQuoteAssessment> assess(String bondId, String expectedCurrency) {
        List<MarketQuote> matches = quotesByBondId.get(bondId);
        if (matches == null) {
            return List.of();
        }
        if (matches.size() > 1) {
            return matches.stream()
                    .map(quote -> failed(
                            quote,
                            MarketQuoteStatus.DUPLICATE,
                            "Multiple market quotes exist for bond_id " + bondId))
                    .toList();
        }
        MarketQuote quote = matches.get(0);
        MarketQuoteStatus status = status(quote, expectedCurrency);
        if (status == MarketQuoteStatus.OK) {
            return List.of(new MarketQuoteAssessment(quote, status, null));
        }
        return List.of(failed(quote, status, message(status, bondId)));
    }

    private MarketQuoteStatus status(MarketQuote quote, String expectedCurrency) {
        if (quote.timestamp() == null) {
            return MarketQuoteStatus.MISSING_TIMESTAMP;
        }
        if (quote.cleanPricePer100() != null
                && quote.cleanPricePer100().signum() <= 0) {
            return MarketQuoteStatus.INVALID_PRICE;
        }
        if (!Objects.equals(quote.currency(), expectedCurrency)) {
            return MarketQuoteStatus.CURRENCY_MISMATCH;
        }
        Duration age = Duration.between(quote.timestamp(), config.valuationTimestamp());
        if (age.compareTo(Duration.ofHours(config.maxAgeHours())) > 0) {
            return MarketQuoteStatus.STALE;
        }
        return MarketQuoteStatus.OK;
    }

    private static MarketQuoteAssessment failed(
            MarketQuote quote, MarketQuoteStatus status, String message) {
        return new MarketQuoteAssessment(quote, status, message);
    }

    private static String message(MarketQuoteStatus status, String bondId) {
        return switch (status) {
            case MISSING_TIMESTAMP -> "Market quote timestamp is missing for bond_id " + bondId;
            case INVALID_PRICE -> "Market quote price must be positive for bond_id " + bondId;
            case CURRENCY_MISMATCH -> "Market quote currency does not match bond_id " + bondId;
            case STALE -> "Market quote is stale for bond_id " + bondId;
            case DUPLICATE -> "Multiple market quotes exist for bond_id " + bondId;
            case OK -> null;
        };
    }
}
