package com.yubi.bondengine.unit;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.validation.BondValidator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BondValidatorTest {
    private final BondValidator validator = new BondValidator();

    @Test
    void acceptsARegularFullySpecifiedBond() {
        assertTrue(validator.validate(validBond()).valid());
    }

    @Test
    void reportsMissingRequiredFields() {
        Bond bond = with(validBond(), null, validBond().faceValue(), validBond().couponRate(),
                validBond().couponFrequency(), validBond().issueDate(), validBond().firstCouponDate(),
                validBond().maturityDate(), validBond().redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.MISSING_FIELD);
    }

    @Test
    void rejectsMaturityOnTheIssueDate() {
        Bond original = validBond();
        Bond bond = new Bond(original.bondId(), original.currency(), original.faceValue(),
                original.couponRate(), original.couponFrequency(), original.issueDate(),
                original.firstCouponDate(), original.issueDate(), original.dayCount(),
                original.couponPolicy(), original.yieldConvention(), original.businessDayConvention(),
                original.calendarId(), original.endOfMonth(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.MATURITY_NOT_AFTER_ISSUE);
    }

    @Test
    void rejectsZeroOrNegativeFaceValue() {
        Bond original = validBond();
        Bond bond = with(original, original.currency(), BigDecimal.ZERO, original.couponRate(),
                original.couponFrequency(), original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.NON_POSITIVE_FACE);
    }

    @Test
    void rejectsCouponRatesOutsideTheDecimalRange() {
        Bond original = validBond();
        Bond aboveOne = with(original, original.currency(), original.faceValue(), new BigDecimal("1.0001"),
                original.couponFrequency(), original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), original.redemptionPer100());
        Bond belowZero = with(original, original.currency(), original.faceValue(), new BigDecimal("-0.0001"),
                original.couponFrequency(), original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), original.redemptionPer100());

        assertHasCode(validator.validate(aboveOne), ValidationErrorCode.INVALID_COUPON_RATE);
        assertHasCode(validator.validate(belowZero), ValidationErrorCode.INVALID_COUPON_RATE);
    }

    @Test
    void rejectsUnsupportedCouponFrequency() {
        Bond original = validBond();
        Bond bond = with(original, original.currency(), original.faceValue(), original.couponRate(),
                3, original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.INVALID_FREQUENCY);
    }

    @Test
    void requiresZeroRateForZeroCouponBonds() {
        Bond original = validBond();
        Bond bond = with(original, original.currency(), original.faceValue(), new BigDecimal("0.05"),
                0, original.issueDate(), null, original.maturityDate(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.ZERO_COUPON_WITH_RATE);
    }

    @Test
    void rejectsNonIsoCurrencyCodes() {
        Bond original = validBond();
        Bond bond = with(original, "US1", original.faceValue(), original.couponRate(),
                original.couponFrequency(), original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.INVALID_CURRENCY);
    }

    @Test
    void rejectsNonPositiveRedemption() {
        Bond original = validBond();
        Bond bond = with(original, original.currency(), original.faceValue(), original.couponRate(),
                original.couponFrequency(), original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), BigDecimal.ZERO);

        assertHasCode(validator.validate(bond), ValidationErrorCode.NON_POSITIVE_REDEMPTION);
    }

    @Test
    void rejectsAnIssueDateOffTheMaturityAnchoredSchedule() {
        Bond original = validBond();
        Bond bond = new Bond(original.bondId(), original.currency(), original.faceValue(),
                original.couponRate(), original.couponFrequency(), LocalDate.of(2025, 1, 16),
                original.firstCouponDate(), original.maturityDate(), original.dayCount(),
                original.couponPolicy(), original.yieldConvention(), original.businessDayConvention(),
                original.calendarId(), original.endOfMonth(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.UNSUPPORTED_STUB);
    }

    @Test
    void rejectsAFirstCouponDateThatDiffersFromTheRegularSchedule() {
        Bond original = validBond();
        Bond bond = new Bond(original.bondId(), original.currency(), original.faceValue(),
                original.couponRate(), original.couponFrequency(), original.issueDate(),
                LocalDate.of(2025, 8, 15), original.maturityDate(), original.dayCount(),
                original.couponPolicy(), original.yieldConvention(), original.businessDayConvention(),
                original.calendarId(), original.endOfMonth(), original.redemptionPer100());

        assertHasCode(validator.validate(bond), ValidationErrorCode.UNSUPPORTED_STUB);
    }

    @Test
    void collectsIssueAndFirstCouponStubErrorsIndependently() {
        Bond original = validBond();
        Bond bond = new Bond(original.bondId(), original.currency(), original.faceValue(),
                original.couponRate(), original.couponFrequency(), LocalDate.of(2025, 1, 16),
                LocalDate.of(2025, 8, 15), original.maturityDate(), original.dayCount(),
                original.couponPolicy(), original.yieldConvention(), original.businessDayConvention(),
                original.calendarId(), original.endOfMonth(), original.redemptionPer100());

        ValidationResult result = validator.validate(bond);

        assertEquals(2, result.errors().stream()
                .filter(error -> error.code() == ValidationErrorCode.UNSUPPORTED_STUB).count());
    }

    @Test
    void collectsMultipleIndependentBondErrors() {
        Bond original = validBond();
        Bond bond = with(original, "US1", BigDecimal.ZERO, new BigDecimal("-0.01"),
                3, original.issueDate(), original.firstCouponDate(),
                original.maturityDate(), BigDecimal.ZERO);
        ValidationResult result = validator.validate(bond);

        assertFalse(result.valid());
        assertTrue(result.errors().size() >= 5);
        assertTrue(result.errors().stream().anyMatch(error -> error.code() == ValidationErrorCode.INVALID_CURRENCY));
        assertTrue(result.errors().stream().anyMatch(error -> error.code() == ValidationErrorCode.NON_POSITIVE_FACE));
        assertTrue(result.errors().stream().anyMatch(error -> error.code() == ValidationErrorCode.INVALID_COUPON_RATE));
    }

    private static Bond validBond() {
        return new Bond(
                "BOND-TEST",
                "USD",
                new BigDecimal("10000"),
                new BigDecimal("0.0725"),
                2,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2030, 1, 15),
                DayCountBasis.ACT_ACT_ICMA,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "US",
                false,
                new BigDecimal("100"));
    }

    private static Bond with(
            Bond original,
            String currency,
            BigDecimal faceValue,
            BigDecimal couponRate,
            int frequency,
            LocalDate issueDate,
            LocalDate firstCouponDate,
            LocalDate maturityDate,
            BigDecimal redemptionPer100) {
        return new Bond(original.bondId(), currency, faceValue, couponRate, frequency, issueDate,
                firstCouponDate, maturityDate, original.dayCount(), original.couponPolicy(),
                original.yieldConvention(), original.businessDayConvention(), original.calendarId(),
                original.endOfMonth(), redemptionPer100);
    }

    private static void assertHasCode(ValidationResult result, ValidationErrorCode expectedCode) {
        assertFalse(result.valid());
        assertTrue(result.errors().stream().anyMatch(error -> error.code() == expectedCode),
                () -> "Expected validation error " + expectedCode + " but got " + result.errors());
    }
}
