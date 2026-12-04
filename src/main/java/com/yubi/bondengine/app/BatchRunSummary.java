package com.yubi.bondengine.app;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.yubi.bondengine.domain.KernelType;

import java.util.Map;

public record BatchRunSummary(
        int total,
        int succeeded,
        int failed,
        @JsonProperty("failures_by_error_code") Map<String, Integer> failuresByErrorCode,
        KernelType kernel,
        @JsonProperty("snapshot_id") String snapshotId,
        @JsonProperty("elapsed_ms") long elapsedMs,
        @JsonProperty("engine_version") String engineVersion) {
}
