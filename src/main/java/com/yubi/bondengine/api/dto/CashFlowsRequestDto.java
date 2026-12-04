package com.yubi.bondengine.api.dto;

import java.time.LocalDate;

public record CashFlowsRequestDto(BondDto bond, LocalDate settlementDate) {
}
