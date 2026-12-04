package com.yubi.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Cash flow amounts are all expressed per 100 face value.
 */
public record CashFlow(
        String bondId,
        LocalDate unadjustedDate,
        LocalDate paymentDate,
        LocalDate accrualStart,
        LocalDate accrualEnd,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal total) {
}
