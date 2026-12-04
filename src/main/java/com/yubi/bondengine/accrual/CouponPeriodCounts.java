package com.yubi.bondengine.accrual;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public record CouponPeriodCounts(
        LocalDate previousCouponDate,
        LocalDate nextCouponDate,
        BigDecimal aDays,
        BigDecimal eDays,
        BigDecimal dscDays,
        int effectivePeriodFrequency) {
    public CouponPeriodCounts {
        Objects.requireNonNull(previousCouponDate, "previousCouponDate must not be null");
        Objects.requireNonNull(nextCouponDate, "nextCouponDate must not be null");
        Objects.requireNonNull(aDays, "aDays must not be null");
        Objects.requireNonNull(eDays, "eDays must not be null");
        Objects.requireNonNull(dscDays, "dscDays must not be null");
        if (!nextCouponDate.isAfter(previousCouponDate)) {
            throw new IllegalArgumentException("nextCouponDate must follow previousCouponDate");
        }
        if (aDays.signum() < 0 || eDays.signum() <= 0) {
            throw new IllegalArgumentException(
                    "aDays must be non-negative and eDays must be positive");
        }
        if (effectivePeriodFrequency <= 0) {
            throw new IllegalArgumentException("effectivePeriodFrequency must be positive");
        }
    }
}
