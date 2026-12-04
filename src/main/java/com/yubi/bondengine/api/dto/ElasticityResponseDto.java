package com.yubi.bondengine.api.dto;

import java.util.List;

public record ElasticityResponseDto(
        Double alpha,
        Double beta,
        Double rSquared,
        int n,
        List<ElasticityCandidateDto> candidates) {
}
