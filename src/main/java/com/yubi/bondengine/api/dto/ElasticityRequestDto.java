package com.yubi.bondengine.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ElasticityRequestDto(
        List<DemandObservationDto> observations,
        List<BigDecimal> candidateYields,
        BondDto bond,
        LocalDate settlementDate,
        String kernel) {
}
