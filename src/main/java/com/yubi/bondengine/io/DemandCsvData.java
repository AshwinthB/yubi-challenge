package com.yubi.bondengine.io;

import com.yubi.bondengine.domain.DemandObservation;

import java.util.List;
import java.util.Objects;

public record DemandCsvData(List<DemandObservation> observations, String dataType) {
    public DemandCsvData {
        observations = List.copyOf(Objects.requireNonNull(observations, "observations"));
        Objects.requireNonNull(dataType, "dataType");
    }
}
