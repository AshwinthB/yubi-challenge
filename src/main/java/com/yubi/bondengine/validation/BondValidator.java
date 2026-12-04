package com.yubi.bondengine.validation;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.regex.Pattern;

public class BondValidator {
    private static final BigDecimal MAX_COUPON_RATE = BigDecimal.ONE;
    private static final Pattern CURRENCY_CODE = Pattern.compile("[A-Z]{3}");

    public ValidationResult validate(Bond bond) {
        List<ValidationError> errors = new ArrayList<>();
        if (bond == null) {
            add(errors, "bond", ValidationErrorCode.MISSING_FIELD, "Bond is required");
            return ValidationResult.fromErrors(errors);
        }

        requireText(errors, bond.bondId(), "bondId");
        validateCurrency(errors, bond.currency());
        validatePositive(errors, bond.faceValue(), "faceValue", ValidationErrorCode.NON_POSITIVE_FACE);
        validateCouponRate(errors, bond.couponRate());
        validateFrequency(errors, bond.couponFrequency());
        if (bond.couponFrequency() == 0
                && bond.couponRate() != null
                && bond.couponRate().signum() != 0) {
            add(errors, "couponRate", ValidationErrorCode.ZERO_COUPON_WITH_RATE,
                    "A zero-coupon bond must have a coupon rate of zero");
        }
        requireDate(errors, bond.issueDate(), "issueDate");
        requireDate(errors, bond.maturityDate(), "maturityDate");
        if (bond.issueDate() != null
                && bond.maturityDate() != null
                && !bond.maturityDate().isAfter(bond.issueDate())) {
            add(errors, "maturityDate", ValidationErrorCode.MATURITY_NOT_AFTER_ISSUE,
                    "Maturity date must be after issue date");
        }
        requireValue(errors, bond.dayCount(), "dayCount");
        requireValue(errors, bond.couponPolicy(), "couponPolicy");
        requireValue(errors, bond.yieldConvention(), "yieldConvention");
        requireValue(errors, bond.businessDayConvention(), "businessDayConvention");
        requireText(errors, bond.calendarId(), "calendarId");
        validatePositive(errors, bond.redemptionPer100(), "redemptionPer100",
                ValidationErrorCode.NON_POSITIVE_REDEMPTION);
        validateScheduleAlignment(bond, errors);

        return ValidationResult.fromErrors(errors);
    }

    private static void validateCouponRate(List<ValidationError> errors, BigDecimal couponRate) {
        if (couponRate == null) {
            add(errors, "couponRate", ValidationErrorCode.MISSING_FIELD, "Coupon rate is required");
        } else if (couponRate.signum() < 0 || couponRate.compareTo(MAX_COUPON_RATE) > 0) {
            add(errors, "couponRate", ValidationErrorCode.INVALID_COUPON_RATE,
                    "Coupon rate must be between 0 and 1 inclusive as a decimal");
        }
    }

    private static void validateFrequency(List<ValidationError> errors, int frequency) {
        if (frequency != 0 && frequency != 1 && frequency != 2 && frequency != 4) {
            add(errors, "couponFrequency", ValidationErrorCode.INVALID_FREQUENCY,
                    "Coupon frequency must be 0, 1, 2, or 4");
        }
    }

    private static void validateScheduleAlignment(Bond bond, List<ValidationError> errors) {
        if (bond.couponFrequency() == 0) {
            if (bond.firstCouponDate() != null) {
                add(errors, "firstCouponDate", ValidationErrorCode.UNSUPPORTED_STUB,
                        "A zero-coupon bond cannot have a first coupon date");
            }
            return;
        }
        if (!isSupportedFrequency(bond.couponFrequency())
                || bond.issueDate() == null
                || bond.maturityDate() == null
                || !bond.maturityDate().isAfter(bond.issueDate())) {
            return;
        }

        int monthsPerPeriod = 12 / bond.couponFrequency();
        long monthsBetween = YearMonth.from(bond.issueDate()).until(YearMonth.from(bond.maturityDate()),
                java.time.temporal.ChronoUnit.MONTHS);
        if (monthsBetween < 0) {
            return;
        }

        long issuePeriodIndex = monthsBetween / monthsPerPeriod;
        LocalDate scheduledDateInIssueMonth = scheduledDate(
                bond.maturityDate(), issuePeriodIndex, monthsPerPeriod, bond.endOfMonth());
        boolean issueDateIsRegular = monthsBetween > 0
                && monthsBetween % monthsPerPeriod == 0
                && bond.issueDate().equals(scheduledDateInIssueMonth);
        if (!issueDateIsRegular) {
            add(errors, "issueDate", ValidationErrorCode.UNSUPPORTED_STUB,
                    "Issue date is not on the regular schedule anchored at maturity");
        }

        if (bond.firstCouponDate() != null) {
            long firstCouponIndex = issuePeriodIndex;
            if (!scheduledDateInIssueMonth.isAfter(bond.issueDate())) {
                firstCouponIndex--;
            }
            if (firstCouponIndex < 0) {
                add(errors, "firstCouponDate", ValidationErrorCode.UNSUPPORTED_STUB,
                        "First coupon date must equal the first regular coupon date after issue");
                return;
            }
            LocalDate firstScheduledDate = scheduledDate(
                    bond.maturityDate(), firstCouponIndex, monthsPerPeriod, bond.endOfMonth());
            if (!bond.firstCouponDate().equals(firstScheduledDate)) {
                add(errors, "firstCouponDate", ValidationErrorCode.UNSUPPORTED_STUB,
                        "First coupon date must equal the first regular coupon date after issue");
            }
        }
    }

    private static LocalDate scheduledDate(
            LocalDate maturityDate, long periodsBack, int monthsPerPeriod, boolean endOfMonth) {
        long monthsBack = Math.multiplyExact(periodsBack, monthsPerPeriod);
        YearMonth targetMonth = YearMonth.from(maturityDate).minusMonths(monthsBack);
        boolean maturityIsMonthEnd = maturityDate.getDayOfMonth()
                == YearMonth.from(maturityDate).lengthOfMonth();
        if (endOfMonth && maturityIsMonthEnd) {
            return targetMonth.atEndOfMonth();
        }
        return targetMonth.atDay(Math.min(maturityDate.getDayOfMonth(), targetMonth.lengthOfMonth()));
    }

    private static boolean isSupportedFrequency(int frequency) {
        return frequency == 1 || frequency == 2 || frequency == 4;
    }

    private static void validateCurrency(List<ValidationError> errors, String currency) {
        if (currency == null || currency.isBlank()) {
            add(errors, "currency", ValidationErrorCode.MISSING_FIELD, "Currency is required");
            return;
        }
        if (!CURRENCY_CODE.matcher(currency).matches()) {
            add(errors, "currency", ValidationErrorCode.INVALID_CURRENCY,
                    "Currency must be a supported three-letter ISO 4217 code");
            return;
        }
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException exception) {
            add(errors, "currency", ValidationErrorCode.INVALID_CURRENCY,
                    "Currency must be a supported three-letter ISO 4217 code");
        }
    }

    private static void validatePositive(
            List<ValidationError> errors,
            BigDecimal value,
            String field,
            ValidationErrorCode nonPositiveCode) {
        if (value == null) {
            add(errors, field, ValidationErrorCode.MISSING_FIELD, field + " is required");
        } else if (value.signum() <= 0) {
            add(errors, field, nonPositiveCode, field + " must be positive");
        }
    }

    private static void requireText(List<ValidationError> errors, String value, String field) {
        if (value == null || value.isBlank()) {
            add(errors, field, ValidationErrorCode.MISSING_FIELD, field + " is required");
        }
    }

    private static void requireDate(List<ValidationError> errors, LocalDate value, String field) {
        if (value == null) {
            add(errors, field, ValidationErrorCode.MISSING_FIELD, field + " is required");
        }
    }

    private static void requireValue(List<ValidationError> errors, Object value, String field) {
        if (value == null) {
            add(errors, field, ValidationErrorCode.MISSING_FIELD, field + " is required");
        }
    }

    private static void add(
            List<ValidationError> errors, String field, ValidationErrorCode code, String message) {
        errors.add(new ValidationError(field, code, message));
    }
}
