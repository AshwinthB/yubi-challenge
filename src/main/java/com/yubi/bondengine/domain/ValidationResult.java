package com.yubi.bondengine.domain;

import java.util.List;

public record ValidationResult(boolean valid, List<ValidationError> errors) {
    public ValidationResult {
        errors = List.copyOf(errors);
        if (valid != errors.isEmpty()) {
            throw new IllegalArgumentException("valid must be true exactly when errors is empty");
        }
    }

    public static ValidationResult fromErrors(List<ValidationError> errors) {
        List<ValidationError> immutableErrors = List.copyOf(errors);
        return new ValidationResult(immutableErrors.isEmpty(), immutableErrors);
    }
}
