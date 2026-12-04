package com.yubi.bondengine.cashflow;

import com.yubi.bondengine.daycount.DayCountConvention;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.daycount.ReferencePeriod;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.schedule.CouponPeriod;
import com.yubi.bondengine.schedule.CouponSchedule;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class CashFlowGenerator {
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final DayCountRegistry dayCountRegistry;

    public CashFlowGenerator(DayCountRegistry dayCountRegistry) {
        this.dayCountRegistry = Objects.requireNonNull(
                dayCountRegistry, "dayCountRegistry must not be null");
    }

    public List<CashFlow> generate(Bond bond, CouponSchedule schedule) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(schedule, "schedule must not be null");
        Objects.requireNonNull(bond.couponPolicy(), "couponPolicy must not be null");
        if (!schedule.bondId().equals(bond.bondId())) {
            throw new IllegalArgumentException("Schedule does not belong to bond " + bond.bondId());
        }

        List<CashFlow> cashFlows = new ArrayList<>(schedule.periods().size());
        for (int index = 0; index < schedule.periods().size(); index++) {
            CouponPeriod period = schedule.periods().get(index);
            BigDecimal coupon = bond.couponFrequency() == 0
                    ? BigDecimal.ZERO
                    : couponAmount(bond, schedule, period);
            BigDecimal principal = index == schedule.periods().size() - 1
                    ? requireAmount(bond.redemptionPer100(), "redemptionPer100")
                    : BigDecimal.ZERO;
            cashFlows.add(new CashFlow(
                    bond.bondId(),
                    period.unadjustedDate(),
                    period.paymentDate(),
                    period.accrualStart(),
                    period.accrualEnd(),
                    coupon,
                    principal,
                    coupon.add(principal)));
        }
        return List.copyOf(cashFlows);
    }

    public List<CashFlow> generateFuture(PricingRequest request, CouponSchedule schedule) {
        Objects.requireNonNull(request, "request must not be null");
        Objects.requireNonNull(schedule, "schedule must not be null");
        LocalDate settlementDate = Objects.requireNonNull(
                request.settlementDate(), "settlementDate must not be null");
        Objects.requireNonNull(request.bond(), "request bond must not be null");
        if (settlementDate.isBefore(schedule.issueDate())
                || !settlementDate.isBefore(schedule.maturityDate())) {
            throw new IllegalArgumentException(
                    "Settlement must be on or after issue and before maturity");
        }
        return generate(request.bond(), schedule).stream()
                .filter(cashFlow -> cashFlow.unadjustedDate().isAfter(settlementDate))
                .toList();
    }

    private BigDecimal couponAmount(Bond bond, CouponSchedule schedule, CouponPeriod period) {
        BigDecimal couponRate = requireAmount(bond.couponRate(), "couponRate");
        if (bond.couponPolicy() == null) {
            throw new IllegalArgumentException("couponPolicy must not be null");
        }
        if (bond.couponPolicy() == CouponAmountPolicy.FIXED_PER_PERIOD) {
            return ONE_HUNDRED.multiply(couponRate)
                    .divide(BigDecimal.valueOf(bond.couponFrequency()), MathContext.DECIMAL128);
        }
        if (bond.couponPolicy() != CouponAmountPolicy.ACCRUAL_BASED) {
            throw new IllegalArgumentException("Unsupported couponPolicy: " + bond.couponPolicy());
        }

        DayCountConvention convention = dayCountRegistry.get(bond.dayCount());
        ReferencePeriod referencePeriod = new ReferencePeriod(
                period.accrualStart(),
                period.accrualEnd(),
                schedule.effectivePeriodFrequency());
        return ONE_HUNDRED.multiply(couponRate).multiply(
                convention.yearFraction(period.accrualStart(), period.accrualEnd(), referencePeriod));
    }

    private static BigDecimal requireAmount(BigDecimal amount, String field) {
        return Objects.requireNonNull(amount, field + " must not be null");
    }
}
