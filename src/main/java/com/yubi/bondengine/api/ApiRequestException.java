package com.yubi.bondengine.api;

import com.yubi.bondengine.api.dto.ApiFieldErrorDto;

import java.util.List;

public final class ApiRequestException extends RuntimeException {
    private final List<ApiFieldErrorDto> errors;

    public ApiRequestException(List<ApiFieldErrorDto> errors) {
        super(errors.isEmpty() ? "Invalid request" : errors.get(0).message());
        this.errors = List.copyOf(errors);
    }

    public List<ApiFieldErrorDto> errors() {
        return errors;
    }
}
