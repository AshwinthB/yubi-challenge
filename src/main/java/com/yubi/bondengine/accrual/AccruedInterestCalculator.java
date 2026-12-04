package com.yubi.bondengine.accrual;

import com.yubi.bondengine.daycount.DayCountConvention;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.daycount.ReferencePeriod;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.schedule.CouponSchedule;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Objects;

public final class AccruedInterestCalculator {
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final CouponPeriodCounter couponPeriodCounter;
    private final DayCountRegistry dayCountRegistry;

    public AccruedInterestCalculator(
            CouponPeriodCounter couponPeriodCounter, DayCountRegistry dayCountRegistry) {
        this.couponPeriodCounter = Objects.requireNonNull(
                couponPeriodCounter, "couponPeriodCounter must not be null");
        this.dayCountRegistry = Objects.requireNonNull(
                dayCountRegistry, "dayCountRegistry must not be null");
    }

    public BigDecimal calculate(Bond bond, CouponSchedule schedule, LocalDate settlementDate) {
        Objects.requireNonNull(bond, "bond must not be null");
        CouponPeriodCounts counts = couponPeriodCounter.count(bond, schedule, settlementDate);
        if (bond.couponFrequency() == 0 || counts.aDays().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal couponRate = Objects.requireNonNull(bond.couponRate(), "couponRate must not be null");
        if (bond.couponPolicy() == CouponAmountPolicy.FIXED_PER_PERIOD) {
            BigDecimal regularCoupon = ONE_HUNDRED.multiply(couponRate)
                    .divide(BigDecimal.valueOf(counts.effectivePeriodFrequency()), MathContext.DECIMAL128);
            return regularCoupon.multiply(counts.aDays())
                    .divide(counts.eDays(), MathContext.DECIMAL128);
        }
        if (bond.couponPolicy() != CouponAmountPolicy.ACCRUAL_BASED) {
            throw new IllegalArgumentException("couponPolicy must not be null");
        }

        DayCountConvention convention = dayCountRegistry.get(bond.dayCount());
        ReferencePeriod referencePeriod = new ReferencePeriod(
                counts.previousCouponDate(),
                counts.nextCouponDate(),
                counts.effectivePeriodFrequency());
        BigDecimal fraction = convention.yearFraction(
                counts.previousCouponDate(), settlementDate, referencePeriod);
        return ONE_HUNDRED.multiply(couponRate).multiply(fraction);
    }
}
