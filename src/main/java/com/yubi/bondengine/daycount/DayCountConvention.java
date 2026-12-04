package com.yubi.bondengine.daycount;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface DayCountConvention {
    long dayCount(LocalDate start, LocalDate end);

    BigDecimal yearFraction(LocalDate start, LocalDate end, ReferencePeriod ref);
}
