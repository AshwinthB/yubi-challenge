package com.yubi.bondengine.schedule;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Immutable regular periods. For coupon bonds, effectivePeriodFrequency equals couponFrequency;
 * for zero-coupon bonds, it is the configured frequency for notional periods only.
 */
public record CouponSchedule(
        String bondId,
        LocalDate issueDate,
        LocalDate maturityDate,
        int effectivePeriodFrequency,
        List<CouponPeriod> periods) {
    public CouponSchedule {
        if (bondId == null || bondId.isBlank()) {
            throw new IllegalArgumentException("bondId must not be blank");
        }
        Objects.requireNonNull(issueDate, "issueDate must not be null");
        Objects.requireNonNull(maturityDate, "maturityDate must not be null");
        if (!maturityDate.isAfter(issueDate)) {
            throw new IllegalArgumentException("maturityDate must be after issueDate");
        }
        if (effectivePeriodFrequency <= 0) {
            throw new IllegalArgumentException("effectivePeriodFrequency must be positive");
        }
        periods = List.copyOf(Objects.requireNonNull(periods, "periods must not be null"));
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("schedule must contain at least one period");
        }
    }
}
