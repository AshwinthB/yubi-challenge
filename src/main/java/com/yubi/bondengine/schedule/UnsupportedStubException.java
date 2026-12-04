package com.yubi.bondengine.schedule;

import com.yubi.bondengine.domain.ValidationErrorCode;

public final class UnsupportedStubException extends IllegalArgumentException {
    public UnsupportedStubException(String message) {
        super(message);
    }

    public ValidationErrorCode errorCode() {
        return ValidationErrorCode.UNSUPPORTED_STUB;
    }
}
