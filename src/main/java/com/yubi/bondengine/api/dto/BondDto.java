package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BondDto(
        String bondId,
        String currency,
        BigDecimal faceValue,
        BigDecimal couponRate,
        Integer couponFrequency,
        LocalDate issueDate,
        LocalDate firstCouponDate,
        LocalDate maturityDate,
        String dayCount,
        String couponPolicy,
        String yieldConvention,
        String businessDayConvention,
        String calendarId,
        Boolean endOfMonth,
        BigDecimal redemptionPer100) {
}
