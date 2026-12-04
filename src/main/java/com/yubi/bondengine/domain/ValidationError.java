package com.yubi.bondengine.domain;

import java.util.Objects;

public record ValidationError(String field, ValidationErrorCode code, String message) {
    public ValidationError {
        Objects.requireNonNull(field, "field must not be null");
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(message, "message must not be null");
    }
}
