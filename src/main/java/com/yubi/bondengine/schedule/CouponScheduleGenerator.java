package com.yubi.bondengine.schedule;

import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.domain.Bond;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Builds regular periods from maturity backwards; each date is derived from maturity, not
 * iteratively from the preceding coupon date.
 */
public final class CouponScheduleGenerator {
    private final EngineConfig config;

    public CouponScheduleGenerator(EngineConfig config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
    }

    public CouponSchedule generate(Bond bond, BusinessCalendar calendar) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        if (!calendar.calendarId().equals(bond.calendarId())) {
            throw new IllegalArgumentException(
                    "Business calendar does not match bond calendarId: " + bond.calendarId());
        }
        if (bond.issueDate() == null || bond.maturityDate() == null
                || !bond.maturityDate().isAfter(bond.issueDate())) {
            throw new IllegalArgumentException("Bond must have issue before maturity");
        }

        int frequency = bond.couponFrequency() == 0
                ? config.zeroCompoundingFrequency()
                : bond.couponFrequency();
        if (frequency != 1 && frequency != 2 && frequency != 4) {
            throw new IllegalArgumentException("Effective period frequency must be 1, 2, or 4");
        }
        if (bond.businessDayConvention() == null) {
            throw new IllegalArgumentException("businessDayConvention must not be null");
        }
        if (bond.couponFrequency() == 0 && bond.firstCouponDate() != null) {
            throw new UnsupportedStubException(
                    "A zero-coupon bond cannot have a first coupon date");
        }

        int monthsPerPeriod = 12 / frequency;
        List<LocalDate> backwards = new ArrayList<>();
        long periodIndex = 0;
        while (true) {
            long monthsBack = Math.multiplyExact(periodIndex, (long) monthsPerPeriod);
            LocalDate couponDate = bond.maturityDate().minusMonths(monthsBack);
            if (bond.endOfMonth()
                    && bond.maturityDate().getDayOfMonth()
                    == YearMonth.from(bond.maturityDate()).lengthOfMonth()) {
                couponDate = YearMonth.from(couponDate).atEndOfMonth();
            }

            if (!couponDate.isAfter(bond.issueDate())) {
                if (!couponDate.equals(bond.issueDate())) {
                    throw new UnsupportedStubException(
                            "Issue date is not on the regular schedule anchored at maturity");
                }
                break;
            }
            backwards.add(couponDate);
            periodIndex = Math.addExact(periodIndex, 1);
        }

        if (bond.firstCouponDate() != null
                && !bond.firstCouponDate().equals(backwards.get(backwards.size() - 1))) {
            throw new UnsupportedStubException(
                    "First coupon date must equal the first scheduled date after issue");
        }

        List<LocalDate> couponDates = new ArrayList<>(backwards.size() + 1);
        couponDates.add(bond.issueDate());
        for (int index = backwards.size() - 1; index >= 0; index--) {
            couponDates.add(backwards.get(index));
        }

        List<CouponPeriod> periods = new ArrayList<>(couponDates.size() - 1);
        for (int index = 1; index < couponDates.size(); index++) {
            LocalDate start = couponDates.get(index - 1);
            LocalDate end = couponDates.get(index);
            periods.add(new CouponPeriod(
                    start,
                    end,
                    end,
                    calendar.adjust(end, bond.businessDayConvention())));
        }
        return new CouponSchedule(
                bond.bondId(), bond.issueDate(), bond.maturityDate(), frequency, periods);
    }
}
