package com.yubi.bondengine.batch;

import com.yubi.bondengine.io.BondCsvRecord;

import java.util.List;
import java.util.Objects;

public record BatchPricingResult(
        List<BondCsvRecord> inputRecords,
        List<PricingOutputRow> outputRows) {
    public BatchPricingResult {
        inputRecords = List.copyOf(Objects.requireNonNull(inputRecords, "inputRecords"));
        outputRows = List.copyOf(Objects.requireNonNull(outputRows, "outputRows"));
        if (inputRecords.size() != outputRows.size()) {
            throw new IllegalArgumentException("Input and output row counts must match");
        }
    }
}
