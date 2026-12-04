package com.yubi.bondengine.api;

import com.yubi.bondengine.api.dto.ApiErrorsDto;
import com.yubi.bondengine.api.dto.ApiFieldErrorDto;
import com.yubi.bondengine.api.dto.ApiFinancialErrorDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.List;

@RestControllerAdvice
public final class ApiExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiRequestException.class)
    public ResponseEntity<ApiErrorsDto> requestError(ApiRequestException exception) {
        return ResponseEntity.badRequest().body(new ApiErrorsDto(exception.errors()));
    }

    @ExceptionHandler(ApiFinancialException.class)
    public ResponseEntity<ApiFinancialErrorDto> financialError(ApiFinancialException exception) {
        return ResponseEntity.unprocessableEntity().body(
                new ApiFinancialErrorDto(exception.code(), exception.getMessage()));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            MultipartException.class
    })
    public ResponseEntity<ApiErrorsDto> malformedRequest(Exception exception) {
        String message = exception instanceof HttpMessageNotReadableException
                ? "Request body contains an invalid value"
                : "Required request input is missing or malformed";
        return ResponseEntity.badRequest().body(new ApiErrorsDto(List.of(
                new ApiFieldErrorDto("request", "INVALID_REQUEST", message))));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiFinancialErrorDto> internalError(Exception exception) {
        LOGGER.error("Unhandled API exception", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiFinancialErrorDto("INTERNAL_ERROR", "An internal error occurred"));
    }
}
