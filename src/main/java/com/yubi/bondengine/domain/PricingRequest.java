package com.yubi.bondengine.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One pricing instruction. Settlement is request-specific, never part of the bond contract.
 */
public record PricingRequest(
        Bond bond,
        LocalDate settlementDate,
        BigDecimal yield,
        BigDecimal marketCleanPricePer100,
        KernelType kernel) {
}
