package com.yubi.bondengine.marketdata;

public final class MarketDataFormatException extends RuntimeException {
    private final int lineNumber;

    public MarketDataFormatException(int lineNumber, String message, Throwable cause) {
        super(message, cause);
        this.lineNumber = lineNumber;
    }

    public int lineNumber() {
        return lineNumber;
    }
}
