package com.yubi.bondengine.pricing;

public final class PricingFailureException extends RuntimeException {
    private final String errorCode;

    public PricingFailureException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
