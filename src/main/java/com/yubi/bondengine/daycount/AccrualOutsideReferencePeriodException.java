package com.yubi.bondengine.daycount;

import java.time.LocalDate;

public class AccrualOutsideReferencePeriodException extends IllegalArgumentException {
    public AccrualOutsideReferencePeriodException(
            LocalDate start, LocalDate end, ReferencePeriod referencePeriod) {
        super("Accrual interval [" + start + ", " + end + "] is outside reference period ["
                + referencePeriod.start() + ", " + referencePeriod.end() + "]");
    }
}
