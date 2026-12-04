package com.yubi.bondengine.unit;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.batch.ExecutionMode;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.schedule.CouponSchedule;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

final class Prompt4TestFixtures {
    private Prompt4TestFixtures() {
    }

    static Bond regularBond(DayCountBasis basis, CouponAmountPolicy policy) {
        return bond(
                "BOND-P4",
                2,
                new BigDecimal("0.08"),
                basis,
                policy,
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2030, 3, 15),
                null,
                false,
                BusinessDayConvention.UNADJUSTED,
                "TEST");
    }

    static Bond bond(
            String bondId,
            int frequency,
            BigDecimal couponRate,
            DayCountBasis basis,
            CouponAmountPolicy policy,
            LocalDate issueDate,
            LocalDate maturityDate,
            LocalDate firstCouponDate,
            boolean endOfMonth,
            BusinessDayConvention businessDayConvention,
            String calendarId) {
        return new Bond(
                bondId,
                "USD",
                new BigDecimal("1000"),
                couponRate,
                frequency,
                issueDate,
                firstCouponDate,
                maturityDate,
                basis,
                policy,
                YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                businessDayConvention,
                calendarId,
                endOfMonth,
                new BigDecimal("100"));
    }

    static CouponSchedule schedule(Bond bond, int zeroCompoundingFrequency, BusinessCalendar calendar) {
        EngineConfig config = new EngineConfig(ExecutionMode.BATCH, zeroCompoundingFrequency);
        return new CouponScheduleGenerator(config).generate(bond, calendar);
    }

    static BusinessCalendar calendar(String calendarId) {
        return BusinessCalendar.of(calendarId, Set.of());
    }
}
