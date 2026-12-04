package com.yubi.bondengine.validation;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Shared validation entry point for CSV, batch and REST pricing requests.
 */
public final class ValidationService {
    private final BondValidator bondValidator;
    private final PricingRequestValidator pricingRequestValidator;

    public ValidationService() {
        this(new BondValidator());
    }

    public ValidationService(BondValidator bondValidator) {
        this.bondValidator = Objects.requireNonNull(
                bondValidator, "bondValidator must not be null");
        this.pricingRequestValidator = new PricingRequestValidator(bondValidator);
    }

    public ValidationResult validate(PricingRequest request) {
        return validate(request, false);
    }

    /**
     * Allows a request with no inline price only when the caller can resolve a market quote.
     */
    public ValidationResult validate(PricingRequest request, boolean allowMarketQuoteLookup) {
        if (request == null) {
            return pricingRequestValidator.validate(null);
        }
        if (request.marketCleanPricePer100() != null
                && request.marketCleanPricePer100().signum() <= 0) {
            List<ValidationError> errors = new ArrayList<>(
                    pricingRequestValidator.validate(request).errors());
            errors.add(new ValidationError(
                    "marketCleanPricePer100",
                    ValidationErrorCode.INVALID_PRICE,
                    "Market clean price must be positive"));
            return ValidationResult.fromErrors(errors);
        }
        if (allowMarketQuoteLookup
                && request.yield() == null
                && request.marketCleanPricePer100() == null) {
            return validateBondAndSettlement(
                    request.bond(), request.settlementDate(), request.kernel());
        }
        return pricingRequestValidator.validate(request);
    }

    public ValidationResult validateBondAndSettlement(
            Bond bond, LocalDate settlementDate, KernelType kernel) {
        List<ValidationError> errors = new ArrayList<>();
        errors.addAll(bondValidator.validate(bond).errors());
        if (settlementDate == null) {
            errors.add(new ValidationError(
                    "settlementDate",
                    ValidationErrorCode.MISSING_FIELD,
                    "Settlement date is required"));
        } else if (bond != null) {
            if (bond.issueDate() != null && settlementDate.isBefore(bond.issueDate())) {
                errors.add(new ValidationError(
                        "settlementDate",
                        ValidationErrorCode.SETTLEMENT_BEFORE_ISSUE,
                        "Settlement date must not be before issue date"));
            }
            if (bond.maturityDate() != null && !settlementDate.isBefore(bond.maturityDate())) {
                errors.add(new ValidationError(
                        "settlementDate",
                        ValidationErrorCode.SETTLEMENT_NOT_BEFORE_MATURITY,
                        "Settlement date must be before maturity date"));
            }
        }
        if (kernel == null) {
            errors.add(new ValidationError(
                    "kernel", ValidationErrorCode.MISSING_FIELD, "Kernel is required"));
        }
        return ValidationResult.fromErrors(errors);
    }
}
