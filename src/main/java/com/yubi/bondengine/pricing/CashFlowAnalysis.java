package com.yubi.bondengine.pricing;

import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.domain.CashFlow;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public record CashFlowAnalysis(
        List<CashFlow> futureCashFlows,
        CouponPeriodCounts couponPeriodCounts,
        BigDecimal accruedInterestPer100) {

    public CashFlowAnalysis {
        futureCashFlows = List.copyOf(
                Objects.requireNonNull(futureCashFlows, "futureCashFlows must not be null"));
        Objects.requireNonNull(couponPeriodCounts, "couponPeriodCounts must not be null");
        Objects.requireNonNull(accruedInterestPer100, "accruedInterestPer100 must not be null");
    }
}
