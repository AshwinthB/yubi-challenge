package com.yubi.bondengine.accrual;

import com.yubi.bondengine.daycount.DayCountConvention;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.schedule.CouponPeriod;
import com.yubi.bondengine.schedule.CouponSchedule;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Counts A (days accrued), E (days in the coupon period), and DSC (days to next coupon).
 *
 * <p>Definitions used by COUPDAYBS, COUPDAYS, and COUPDAYSNC:</p>
 * <table>
 *   <caption>Coupon-period day counts</caption>
 *   <tr><th>Basis</th><th>A</th><th>E</th><th>DSC</th></tr>
 *   <tr><td>THIRTY_360_US, THIRTY_E_360</td>
 *       <td>Convention day count from PCD to settlement</td>
 *       <td>360 / frequency</td><td>E - A</td></tr>
 *   <tr><td>ACT_ACT_ICMA, ACT_ACT_ISDA</td>
 *       <td>Actual PCD-to-settlement days</td>
 *       <td>Actual PCD-to-NCD days</td><td>Actual settlement-to-NCD days</td></tr>
 *   <tr><td>ACT_360</td>
 *       <td>Actual PCD-to-settlement days</td>
 *       <td>360 / frequency</td><td>Actual settlement-to-NCD days</td></tr>
 *   <tr><td>ACT_365F</td>
 *       <td>Actual PCD-to-settlement days</td>
 *       <td>365 / frequency</td><td>Actual settlement-to-NCD days</td></tr>
 * </table>
 *
 * <p>For 30/360 bases, the specified DSC = E - A may be negative when A exceeds
 * 360 / frequency. Preserve that convention-derived value.</p>
 *
 * <p>When settlement equals a coupon date, that date is PCD and A is zero.</p>
 */
public final class CouponPeriodCounter {
    private final DayCountRegistry dayCountRegistry;

    public CouponPeriodCounter(DayCountRegistry dayCountRegistry) {
        this.dayCountRegistry = Objects.requireNonNull(
                dayCountRegistry, "dayCountRegistry must not be null");
    }

    public CouponPeriodCounts count(
            Bond bond, CouponSchedule schedule, LocalDate settlementDate) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(schedule, "schedule must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        if (!schedule.bondId().equals(bond.bondId())) {
            throw new IllegalArgumentException("Schedule does not belong to bond " + bond.bondId());
        }
        if (settlementDate.isBefore(schedule.issueDate())
                || !settlementDate.isBefore(schedule.maturityDate())) {
            throw new IllegalArgumentException(
                    "Settlement must be on or after issue and before maturity");
        }

        CouponPeriod containingPeriod = schedule.periods().stream()
                .filter(period -> !settlementDate.isBefore(period.accrualStart())
                        && settlementDate.isBefore(period.accrualEnd()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No coupon period contains settlement date " + settlementDate));

        LocalDate pcd = containingPeriod.accrualStart();
        LocalDate ncd = containingPeriod.accrualEnd();
        int frequency = schedule.effectivePeriodFrequency();
        DayCountConvention convention = dayCountRegistry.get(bond.dayCount());
        long actualA = ChronoUnit.DAYS.between(pcd, settlementDate);
        long actualDsc = ChronoUnit.DAYS.between(settlementDate, ncd);

        BigDecimal aDays;
        BigDecimal eDays;
        BigDecimal dscDays;
        DayCountBasis basis = bond.dayCount();
        if (basis == DayCountBasis.THIRTY_360_US || basis == DayCountBasis.THIRTY_E_360) {
            aDays = BigDecimal.valueOf(convention.dayCount(pcd, settlementDate));
            eDays = BigDecimal.valueOf(360L / frequency);
            dscDays = eDays.subtract(aDays);
        } else if (basis == DayCountBasis.ACT_360) {
            aDays = BigDecimal.valueOf(actualA);
            eDays = BigDecimal.valueOf(360L / frequency);
            dscDays = BigDecimal.valueOf(actualDsc);
        } else if (basis == DayCountBasis.ACT_365F) {
            aDays = BigDecimal.valueOf(actualA);
            eDays = BigDecimal.valueOf(365)
                    .divide(BigDecimal.valueOf(frequency), MathContext.DECIMAL128);
            dscDays = BigDecimal.valueOf(actualDsc);
        } else {
            aDays = BigDecimal.valueOf(actualA);
            eDays = BigDecimal.valueOf(ChronoUnit.DAYS.between(pcd, ncd));
            dscDays = BigDecimal.valueOf(actualDsc);
        }
        if (dscDays.signum() < 0
                && basis != DayCountBasis.THIRTY_360_US
                && basis != DayCountBasis.THIRTY_E_360) {
            throw new IllegalArgumentException(
                    "DSC must be non-negative for actual-day conventions");
        }
        return new CouponPeriodCounts(pcd, ncd, aDays, eDays, dscDays, frequency);
    }
}
