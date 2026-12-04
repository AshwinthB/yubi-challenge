package com.yubi.bondengine.app;

import java.nio.file.Path;

public record BatchRunResult(
        BatchRunSummary summary,
        Path pricingResults,
        Path elasticityResults,
        Path runSummary) {
}
