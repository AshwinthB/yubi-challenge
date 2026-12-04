package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CashFlowDto(
        LocalDate unadjustedDate,
        LocalDate paymentDate,
        LocalDate accrualStart,
        LocalDate accrualEnd,
        BigDecimal couponAmountPer100,
        BigDecimal principalAmountPer100,
        BigDecimal totalPer100) {
}
