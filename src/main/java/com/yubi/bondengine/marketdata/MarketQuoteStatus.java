package com.yubi.bondengine.marketdata;

public enum MarketQuoteStatus {
    OK,
    STALE,
    INVALID_PRICE,
    CURRENCY_MISMATCH,
    MISSING_TIMESTAMP,
    DUPLICATE
}
