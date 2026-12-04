package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CashFlowsResponseDto(
        List<CashFlowDto> futureCashFlows,
        LocalDate previousCouponDate,
        LocalDate nextCouponDate,
        BigDecimal aDays,
        BigDecimal eDays,
        BigDecimal dscDays,
        BigDecimal accruedInterestPer100) {
}
