package com.yubi.bondengine.validation;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class PricingRequestValidator {
    private static final BigDecimal MINIMUM_SUPPORTED_YIELD = new BigDecimal("-0.5");
    private static final BigDecimal MAXIMUM_SUPPORTED_YIELD = BigDecimal.ONE;

    private final BondValidator bondValidator;

    public PricingRequestValidator(BondValidator bondValidator) {
        this.bondValidator = Objects.requireNonNull(bondValidator, "bondValidator must not be null");
    }

    public ValidationResult validate(PricingRequest request) {
        List<ValidationError> errors = new ArrayList<>();
        if (request == null) {
            errors.add(error("request", ValidationErrorCode.MISSING_FIELD, "Pricing request is required"));
            return ValidationResult.fromErrors(errors);
        }

        if (request.bond() == null) {
            errors.add(error("bond", ValidationErrorCode.MISSING_FIELD, "Bond is required"));
        } else {
            errors.addAll(bondValidator.validate(request.bond()).errors());
        }

        LocalDate settlementDate = request.settlementDate();
        if (settlementDate == null) {
            errors.add(error("settlementDate", ValidationErrorCode.MISSING_FIELD,
                    "Settlement date is required"));
        } else if (request.bond() != null) {
            LocalDate issueDate = request.bond().issueDate();
            LocalDate maturityDate = request.bond().maturityDate();
            if (issueDate != null && settlementDate.isBefore(issueDate)) {
                errors.add(error("settlementDate", ValidationErrorCode.SETTLEMENT_BEFORE_ISSUE,
                        "Settlement date must not be before issue date"));
            }
            if (maturityDate != null && !settlementDate.isBefore(maturityDate)) {
                errors.add(error("settlementDate", ValidationErrorCode.SETTLEMENT_NOT_BEFORE_MATURITY,
                        "Settlement date must be before maturity date"));
            }
        }

        if (request.yield() != null && request.marketCleanPricePer100() != null) {
            errors.add(error("yield,marketCleanPricePer100", ValidationErrorCode.AMBIGUOUS_PRICING_INPUT,
                    "Supply exactly one of yield or market clean price"));
        } else if (request.yield() == null && request.marketCleanPricePer100() == null) {
            errors.add(error("yield,marketCleanPricePer100", ValidationErrorCode.MISSING_FIELD,
                    "Supply exactly one of yield or market clean price"));
        }

        if (request.yield() != null
                && (request.yield().compareTo(MINIMUM_SUPPORTED_YIELD) < 0
                || request.yield().compareTo(MAXIMUM_SUPPORTED_YIELD) > 0)) {
            errors.add(error("yield", ValidationErrorCode.YIELD_OUT_OF_RANGE,
                    "Annual yield must be in the supported interval [-0.5, 1.0]"));
        }
        if (request.kernel() == null) {
            errors.add(error("kernel", ValidationErrorCode.MISSING_FIELD, "Kernel is required"));
        }

        return ValidationResult.fromErrors(errors);
    }

    private static ValidationError error(String field, ValidationErrorCode code, String message) {
        return new ValidationError(field, code, message);
    }
}
