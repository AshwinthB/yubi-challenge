package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record YieldRequestDto(
        BondDto bond,
        LocalDate settlementDate,
        BigDecimal cleanPrice,
        String kernel) {
}
