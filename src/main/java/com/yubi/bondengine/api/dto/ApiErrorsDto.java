package com.yubi.bondengine.api.dto;

import java.util.List;

public record ApiErrorsDto(List<ApiFieldErrorDto> errors) {
    public ApiErrorsDto {
        errors = List.copyOf(errors);
    }
}
