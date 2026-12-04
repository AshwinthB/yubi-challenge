package com.yubi.bondengine.daycount;

import java.time.LocalDate;

public record ReferencePeriod(LocalDate start, LocalDate end, int frequency) {
    public ReferencePeriod {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Reference period dates must not be null");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Reference period end must be after its start");
        }
        if (frequency <= 0) {
            throw new IllegalArgumentException("Reference period frequency must be positive");
        }
    }
}
