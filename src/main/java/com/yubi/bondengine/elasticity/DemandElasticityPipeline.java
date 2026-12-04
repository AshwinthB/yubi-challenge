package com.yubi.bondengine.elasticity;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.pricing.PricingKernel;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Applies a fitted demand model to a bond price without feeding demand estimates back into
 * valuation. Results are descriptive and make no causal claim.
 */
public final class DemandElasticityPipeline {
    private static final MathContext MATH_CONTEXT = MathContext.DECIMAL128;
    private static final BigDecimal FACE_UNIT = new BigDecimal("100");

    private final PricingKernel referenceKernel;
    private final PricingKernel optimizedKernel;
    private final String marketSnapshotId;

    public DemandElasticityPipeline(
            PricingKernel referenceKernel,
            PricingKernel optimizedKernel,
            String marketSnapshotId) {
        this.referenceKernel = Objects.requireNonNull(
                referenceKernel, "referenceKernel must not be null");
        this.optimizedKernel = Objects.requireNonNull(
                optimizedKernel, "optimizedKernel must not be null");
        if (marketSnapshotId == null || marketSnapshotId.isBlank()) {
            throw new IllegalArgumentException("marketSnapshotId must not be blank");
        }
        this.marketSnapshotId = marketSnapshotId;
    }

    public DemandPipelineResult evaluate(
            Bond bond,
            LocalDate settlementDate,
            BigDecimal candidateYield,
            KernelType kernelType,
            LogLogOlsResult model) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        Objects.requireNonNull(candidateYield, "candidateYield must not be null");
        Objects.requireNonNull(kernelType, "kernelType must not be null");
        Objects.requireNonNull(model, "model must not be null");
        if (model.status() != ElasticityRegressionStatus.SUCCESS) {
            throw new IllegalArgumentException("A successful elasticity model is required");
        }

        PricingRequest request = new PricingRequest(
                bond, settlementDate, candidateYield, null, kernelType);
        PricingKernel kernel = kernelType == KernelType.REFERENCE
                ? referenceKernel
                : optimizedKernel;
        PricingResult priced = kernel.price(request);
        if (priced.status() != PricingStatus.SUCCESS || priced.cleanPricePer100() == null) {
            throw new IllegalStateException(
                    "Bond pricing failed before demand estimation: "
                            + priced.errorCode() + ": " + priced.errorMessage());
        }

        double price = priced.cleanPricePer100().doubleValue();
        double expectedQuantityValue = StrictMath.exp(model.alpha())
                * StrictMath.pow(price, model.beta());
        if (!(expectedQuantityValue > 0.0) || !Double.isFinite(expectedQuantityValue)) {
            throw new IllegalStateException("Expected demand is not finite and positive");
        }
        BigDecimal expectedQuantity = BigDecimal.valueOf(expectedQuantityValue);
        BigDecimal expectedProceeds = expectedQuantity
                .multiply(priced.cleanPricePer100(), MATH_CONTEXT)
                .divide(FACE_UNIT, MATH_CONTEXT);
        return new DemandPipelineResult(
                candidateYield,
                priced.cleanPricePer100(),
                expectedQuantity,
                expectedProceeds,
                marketSnapshotId);
    }
}
