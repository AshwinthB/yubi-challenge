package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public record BatchRunConfig(
        Path bondsInput,
        Path marketInput,
        Path demandInput,
        Path outputDirectory,
        KernelType kernel,
        List<BigDecimal> candidateYields,
        String elasticityTargetBondId,
        String engineVersion) {

    public BatchRunConfig {
        Objects.requireNonNull(bondsInput, "bondsInput must not be null");
        Objects.requireNonNull(marketInput, "marketInput must not be null");
        Objects.requireNonNull(demandInput, "demandInput must not be null");
        Objects.requireNonNull(outputDirectory, "outputDirectory must not be null");
        Objects.requireNonNull(kernel, "kernel must not be null");
        candidateYields = List.copyOf(
                Objects.requireNonNull(candidateYields, "candidateYields must not be null"));
        if (candidateYields.isEmpty()) {
            throw new IllegalArgumentException("candidateYields must not be empty");
        }
        if (elasticityTargetBondId == null || elasticityTargetBondId.isBlank()) {
            throw new IllegalArgumentException("elasticityTargetBondId must not be blank");
        }
        if (engineVersion == null || engineVersion.isBlank()) {
            throw new IllegalArgumentException("engineVersion must not be blank");
        }
    }
}
