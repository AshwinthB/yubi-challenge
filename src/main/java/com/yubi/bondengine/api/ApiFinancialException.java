package com.yubi.bondengine.api;

public final class ApiFinancialException extends RuntimeException {
    private final String code;

    public ApiFinancialException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
