package com.yubi.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable contractual terms. In this version, issueDate is also the accrual start date.
 */
public record Bond(
        String bondId,
        String currency,
        BigDecimal faceValue,
        BigDecimal couponRate,
        int couponFrequency,
        LocalDate issueDate,
        LocalDate firstCouponDate,
        LocalDate maturityDate,
        DayCountBasis dayCount,
        CouponAmountPolicy couponPolicy,
        YieldConvention yieldConvention,
        BusinessDayConvention businessDayConvention,
        String calendarId,
        boolean endOfMonth,
        BigDecimal redemptionPer100) {
}
