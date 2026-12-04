package com.yubi.bondengine.io;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationResult;

public record BondCsvRecord(
        int lineNumber,
        Bond bond,
        PricingRequest pricingRequest,
        ValidationResult validationResult) {
    public boolean valid() {
        return validationResult.valid();
    }
}
