package com.yubi.bondengine.marketdata;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolver;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Applies the specified pricing-input precedence while keeping quote lookup out of explicit-yield
 * requests.
 */
public final class MarketPricingService {
    private final MarketDataSnapshot snapshot;
    private final OptimizedKernel optimizedKernel;
    private final ReferenceKernel referenceKernel;
    private final YieldSolver yieldSolver;

    public MarketPricingService(
            MarketDataSnapshot snapshot,
            OptimizedKernel optimizedKernel,
            ReferenceKernel referenceKernel,
            YieldSolver yieldSolver) {
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot must not be null");
        this.optimizedKernel = Objects.requireNonNull(
                optimizedKernel, "optimizedKernel must not be null");
        this.referenceKernel = Objects.requireNonNull(
                referenceKernel, "referenceKernel must not be null");
        this.yieldSolver = Objects.requireNonNull(yieldSolver, "yieldSolver must not be null");
    }

    public MarketPricingOutput price(PricingRequest request) {
        if (request == null || request.bond() == null) {
            return output(failure(null, "NO_PRICING_INPUT", "Bond pricing input is missing"));
        }
        if (request.yield() != null && request.marketCleanPricePer100() != null) {
            return output(failure(
                    request.bond().bondId(),
                    "AMBIGUOUS_PRICING_INPUT",
                    "Supply exactly one of yield or market clean price"));
        }
        if (request.kernel() == null) {
            return output(failure(
                    request.bond().bondId(), "MISSING_FIELD", "Pricing kernel is required"));
        }
        if (request.yield() != null) {
            return output(priceAtYield(request.bond(), request.settlementDate(),
                    request.yield(), request.kernel()));
        }
        if (request.marketCleanPricePer100() != null) {
            return output(priceFromMarketPrice(
                    request.bond(),
                    request.settlementDate(),
                    request.marketCleanPricePer100(),
                    request.kernel()));
        }

        List<MarketQuoteAssessment> assessments = snapshot.assess(
                request.bond().bondId(), request.bond().currency());
        if (assessments.isEmpty()) {
            return output(failure(
                    request.bond().bondId(), "NO_PRICING_INPUT", "No usable market price is available"));
        }
        MarketQuoteAssessment assessment = assessments.get(0);
        if (assessment.status() != MarketQuoteStatus.OK) {
            return output(failure(
                    request.bond().bondId(),
                    assessment.status().name(),
                    assessment.errorMessage()));
        }
        BigDecimal marketPrice = assessment.quote().cleanPricePer100();
        if (marketPrice == null) {
            return output(failure(
                    request.bond().bondId(),
                    "NO_PRICING_INPUT",
                    "The OK market quote has no clean price"));
        }
        return output(priceFromMarketPrice(
                request.bond(), request.settlementDate(), marketPrice, request.kernel()));
    }

    private PricingResult priceFromMarketPrice(
            Bond bond, LocalDate settlementDate, BigDecimal cleanPrice, KernelType kernelType) {
        PricingRequest solveRequest = new PricingRequest(
                bond, settlementDate, null, cleanPrice, KernelType.OPTIMIZED);
        YieldResult solved = yieldSolver.solve(solveRequest);
        if (solved.status() != com.yubi.bondengine.yieldsolver.YieldSolveStatus.SUCCESS) {
            return failure(
                    bond.bondId(),
                    solved.status().name(),
                    "Yield solve failed for the supplied clean price");
        }
        return priceAtYield(bond, settlementDate, solved.yield(), kernelType);
    }

    private PricingResult priceAtYield(
            Bond bond, LocalDate settlementDate, BigDecimal yield, KernelType kernelType) {
        PricingRequest request = new PricingRequest(
                bond, settlementDate, yield, null, kernelType);
        return switch (kernelType) {
            case REFERENCE -> referenceKernel.price(request);
            case OPTIMIZED -> optimizedKernel.price(request);
        };
    }

    private MarketPricingOutput output(PricingResult result) {
        return new MarketPricingOutput(result, snapshot.snapshotId());
    }

    private static PricingResult failure(String bondId, String errorCode, String message) {
        return new PricingResult(
                bondId,
                PricingStatus.FAILED,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                errorCode,
                message);
    }
}
