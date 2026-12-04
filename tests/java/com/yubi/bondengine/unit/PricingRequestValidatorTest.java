package com.yubi.bondengine.unit;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.validation.BondValidator;
import com.yubi.bondengine.validation.PricingRequestValidator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingRequestValidatorTest {
    private final PricingRequestValidator validator = new PricingRequestValidator(new BondValidator());

    @Test
    void rejectsSettlementBeforeIssue() {
        ValidationResult result = validator.validate(new PricingRequest(
                validBond(), LocalDate.of(2024, 12, 31), new BigDecimal("0.05"), null, KernelType.REFERENCE));

        assertHasCode(result, ValidationErrorCode.SETTLEMENT_BEFORE_ISSUE);
    }

    @Test
    void rejectsSettlementOnOrAfterMaturity() {
        Bond bond = validBond();
        ValidationResult result = validator.validate(new PricingRequest(
                bond, bond.maturityDate(), new BigDecimal("0.05"), null, KernelType.REFERENCE));

        assertHasCode(result, ValidationErrorCode.SETTLEMENT_NOT_BEFORE_MATURITY);
    }

    @Test
    void requiresExactlyOnePricingInput() {
        ValidationResult result = validator.validate(new PricingRequest(
                validBond(), LocalDate.of(2026, 1, 15), null, null, KernelType.REFERENCE));

        assertHasCode(result, ValidationErrorCode.MISSING_FIELD);
    }

    @Test
    void rejectsBothPricingInputsAsAmbiguous() {
        ValidationResult result = validator.validate(new PricingRequest(
                validBond(), LocalDate.of(2026, 1, 15),
                new BigDecimal("0.05"), new BigDecimal("99"), KernelType.REFERENCE));

        assertHasCode(result, ValidationErrorCode.AMBIGUOUS_PRICING_INPUT);
    }

    @Test
    void rejectsYieldsOutsideTheSupportedAnnualRange() {
        ValidationResult result = validator.validate(new PricingRequest(
                validBond(), LocalDate.of(2026, 1, 15), new BigDecimal("1.0001"), null,
                KernelType.REFERENCE));

        assertHasCode(result, ValidationErrorCode.YIELD_OUT_OF_RANGE);
    }

    @Test
    void acceptsBothInclusiveYieldBoundaries() {
        assertTrue(validator.validate(new PricingRequest(validBond(), LocalDate.of(2026, 1, 15),
                new BigDecimal("-0.5"), null, KernelType.REFERENCE)).valid());
        assertTrue(validator.validate(new PricingRequest(validBond(), LocalDate.of(2026, 1, 15),
                BigDecimal.ONE, null, KernelType.REFERENCE)).valid());
        assertHasCode(validator.validate(new PricingRequest(validBond(), LocalDate.of(2026, 1, 15),
                new BigDecimal("-0.5001"), null, KernelType.REFERENCE)),
                ValidationErrorCode.YIELD_OUT_OF_RANGE);
    }

    private static Bond validBond() {
        return new Bond(
                "BOND-TEST",
                "USD",
                new BigDecimal("10000"),
                new BigDecimal("0.05"),
                2,
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2030, 1, 15),
                DayCountBasis.ACT_365F,
                CouponAmountPolicy.FIXED_PER_PERIOD,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                BusinessDayConvention.UNADJUSTED,
                "US",
                false,
                new BigDecimal("100"));
    }

    private static void assertHasCode(ValidationResult result, ValidationErrorCode expectedCode) {
        assertTrue(result.errors().stream().anyMatch(error -> error.code() == expectedCode),
                () -> "Expected validation error " + expectedCode + " but got " + result.errors());
    }
}
