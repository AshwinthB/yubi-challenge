package com.yubi.bondengine.daycount;

import com.yubi.bondengine.domain.DayCountBasis;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

public final class DayCountRegistry {
    private final Map<DayCountBasis, DayCountConvention> conventions;

    public DayCountRegistry() {
        EnumMap<DayCountBasis, DayCountConvention> entries = new EnumMap<>(DayCountBasis.class);
        entries.put(DayCountBasis.ACT_360, new Act360Convention());
        entries.put(DayCountBasis.ACT_365F, new Act365fConvention());
        entries.put(DayCountBasis.ACT_ACT_ISDA, new ActActIsdaConvention());
        entries.put(DayCountBasis.ACT_ACT_ICMA, new ActActIcmaConvention());
        entries.put(DayCountBasis.THIRTY_360_US, new Thirty360UsConvention());
        entries.put(DayCountBasis.THIRTY_E_360, new ThirtyE360Convention());
        conventions = Collections.unmodifiableMap(entries);
    }

    public DayCountConvention get(DayCountBasis basis) {
        DayCountConvention convention = conventions.get(basis);
        if (convention == null) {
            throw new UnsupportedConventionException(basis == null ? "null" : basis.name());
        }
        return convention;
    }

    public Map<DayCountBasis, DayCountConvention> conventions() {
        return conventions;
    }
}
