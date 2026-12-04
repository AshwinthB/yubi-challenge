package com.yubi.bondengine.api.dto;

import java.util.List;

public record ConventionsResponseDto(
        List<String> dayCounts,
        List<String> couponPolicies,
        List<String> businessDayConventions,
        List<Integer> frequencies,
        List<String> unsupportedFeatures) {
}
