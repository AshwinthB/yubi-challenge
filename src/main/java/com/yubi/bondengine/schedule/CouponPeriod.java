package com.yubi.bondengine.schedule;

import java.time.LocalDate;
import java.util.Objects;

public record CouponPeriod(
        LocalDate accrualStart,
        LocalDate accrualEnd,
        LocalDate unadjustedDate,
        LocalDate paymentDate) {
    public CouponPeriod {
        Objects.requireNonNull(accrualStart, "accrualStart must not be null");
        Objects.requireNonNull(accrualEnd, "accrualEnd must not be null");
        Objects.requireNonNull(unadjustedDate, "unadjustedDate must not be null");
        Objects.requireNonNull(paymentDate, "paymentDate must not be null");
        if (!accrualEnd.isAfter(accrualStart)) {
            throw new IllegalArgumentException("accrualEnd must be after accrualStart");
        }
        if (!unadjustedDate.equals(accrualEnd)) {
            throw new IllegalArgumentException("unadjustedDate must equal accrualEnd");
        }
    }
}
