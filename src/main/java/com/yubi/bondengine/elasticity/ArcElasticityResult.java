package com.yubi.bondengine.elasticity;

import java.util.Objects;

public record ArcElasticityResult(Double elasticity, ArcElasticityStatus status) {
    public ArcElasticityResult {
        Objects.requireNonNull(status, "status must not be null");
        if ((status == ArcElasticityStatus.SUCCESS) != (elasticity != null)) {
            throw new IllegalArgumentException(
                    "Elasticity must be present only for a successful calculation");
        }
    }
}
