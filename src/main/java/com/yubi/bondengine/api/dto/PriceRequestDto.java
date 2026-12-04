package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PriceRequestDto(
        BondDto bond,
        LocalDate settlementDate,
        BigDecimal yield,
        BigDecimal marketCleanPrice,
        String kernel) {
}
