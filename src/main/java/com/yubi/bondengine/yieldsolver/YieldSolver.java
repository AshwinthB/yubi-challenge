package com.yubi.bondengine.yieldsolver;

import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Solves periodic street-convention yield from market clean price with Brent's method.
 */
public final class YieldSolver {
    private static final double INITIAL_LOWER = -0.2;
    private static final double INITIAL_UPPER = 0.5;
    private static final double WIDE_LOWER = -0.5;
    private static final double WIDE_UPPER = 1.0;
    private static final double RESIDUAL_TOLERANCE = 1e-10;
    private static final double BRACKET_TOLERANCE = 1e-14;
    private static final int MAX_ITERATIONS = 200;
    private static final BigDecimal REFERENCE_TOLERANCE = new BigDecimal("1e-8");
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final OptimizedKernel optimizedKernel;
    private final ReferenceKernel referenceKernel;

    public YieldSolver(OptimizedKernel optimizedKernel, ReferenceKernel referenceKernel) {
        this.optimizedKernel = Objects.requireNonNull(
                optimizedKernel, "optimizedKernel must not be null");
        this.referenceKernel = Objects.requireNonNull(
                referenceKernel, "referenceKernel must not be null");
    }

    /**
     * The request must contain a positive market clean price and no yield.
     */
    public YieldResult solve(PricingRequest request) {
        if (request == null
                || request.marketCleanPricePer100() == null
                || request.marketCleanPricePer100().signum() <= 0) {
            return failure(YieldSolveStatus.INVALID_PRICE, 0, null, null, null);
        }
        if (request.yield() != null) {
            throw new IllegalArgumentException("Yield solve request must not already contain a yield");
        }
        Objects.requireNonNull(request.bond(), "bond must not be null");
        Objects.requireNonNull(request.settlementDate(), "settlementDate must not be null");

        BigDecimal target = request.marketCleanPricePer100();
        Point lower = evaluate(request, target, INITIAL_LOWER);
        Point upper = evaluate(request, target, INITIAL_UPPER);

        if (isRoot(lower)) {
            return verify(request, target, lower, 0);
        }
        if (isRoot(upper)) {
            return verify(request, target, upper, 0);
        }
        if (!hasSignChange(lower, upper)) {
            lower = evaluate(request, target, WIDE_LOWER);
            upper = evaluate(request, target, WIDE_UPPER);
            if (isRoot(lower)) {
                return verify(request, target, lower, 0);
            }
            if (isRoot(upper)) {
                return verify(request, target, upper, 0);
            }
            if (!hasSignChange(lower, upper)) {
                Point best = closer(lower, upper);
                return failure(
                        YieldSolveStatus.NO_BRACKET, 0, best.residualAmount(), null, null);
            }
        }

        Point a = lower;
        Point b = upper;
        if (StrictMath.abs(a.residual()) < StrictMath.abs(b.residual())) {
            Point temporary = a;
            a = b;
            b = temporary;
        }
        Point c = a;
        Point d = c;
        boolean usedBisection = true;

        for (int iteration = 1; iteration <= MAX_ITERATIONS; iteration++) {
            Point best = closer(a, b);
            if (isRoot(best)) {
                return verify(request, target, best, iteration - 1);
            }
            if (StrictMath.abs(b.yield() - a.yield()) < BRACKET_TOLERANCE) {
                return verify(request, target, best, iteration - 1);
            }

            double candidate;
            if (a.residual() != c.residual()
                    && b.residual() != c.residual()) {
                candidate = a.yield() * b.residual() * c.residual()
                        / ((a.residual() - b.residual()) * (a.residual() - c.residual()))
                        + b.yield() * a.residual() * c.residual()
                        / ((b.residual() - a.residual()) * (b.residual() - c.residual()))
                        + c.yield() * a.residual() * b.residual()
                        / ((c.residual() - a.residual()) * (c.residual() - b.residual()));
            } else {
                candidate = b.yield()
                        - b.residual() * (b.yield() - a.yield())
                        / (b.residual() - a.residual());
            }

            double boundary = (3.0 * a.yield() + b.yield()) / 4.0;
            boolean outsideSafeInterval = !Double.isFinite(candidate)
                    || candidate < StrictMath.min(boundary, b.yield())
                    || candidate > StrictMath.max(boundary, b.yield());
            boolean insufficientBisectionProgress = usedBisection
                    ? StrictMath.abs(candidate - b.yield())
                            >= StrictMath.abs(b.yield() - c.yield()) / 2.0
                    : StrictMath.abs(candidate - b.yield())
                            >= StrictMath.abs(c.yield() - d.yield()) / 2.0;
            boolean bracketTooNarrowForInterpolation = usedBisection
                    ? StrictMath.abs(b.yield() - c.yield()) < BRACKET_TOLERANCE
                    : StrictMath.abs(c.yield() - d.yield()) < BRACKET_TOLERANCE;

            if (outsideSafeInterval || insufficientBisectionProgress
                    || bracketTooNarrowForInterpolation) {
                candidate = (a.yield() + b.yield()) / 2.0;
                usedBisection = true;
            } else {
                usedBisection = false;
            }

            Point next = evaluate(request, target, candidate);
            d = c;
            c = b;
            if (hasSignChange(a, next)) {
                b = next;
            } else {
                a = next;
            }
            if (StrictMath.abs(a.residual()) < StrictMath.abs(b.residual())) {
                Point temporary = a;
                a = b;
                b = temporary;
            }

            best = closer(a, b);
            if (isRoot(best)
                    || StrictMath.abs(b.yield() - a.yield()) < BRACKET_TOLERANCE) {
                return verify(request, target, best, iteration);
            }
        }

        return failure(
                YieldSolveStatus.NON_CONVERGENCE,
                MAX_ITERATIONS,
                closer(a, b).residualAmount(),
                null,
                null);
    }

    private Point evaluate(PricingRequest request, BigDecimal target, double yield) {
        PricingRequest candidateRequest = withYield(request, BigDecimal.valueOf(yield), KernelType.OPTIMIZED);
        PricingResult result = optimizedKernel.price(candidateRequest);
        if (result.status() != PricingStatus.SUCCESS || result.cleanPricePer100() == null) {
            throw new IllegalStateException(
                    "Optimized pricing failed during yield solve: "
                            + result.errorCode() + ": " + result.errorMessage());
        }
        BigDecimal residualAmount = result.cleanPricePer100().subtract(target);
        return new Point(yield, residualAmount.doubleValue(), residualAmount);
    }

    private YieldResult verify(PricingRequest request, BigDecimal target, Point point, int iterations) {
        PricingRequest referenceRequest = withYield(
                request, BigDecimal.valueOf(point.yield()), KernelType.REFERENCE);
        PricingResult reference = referenceKernel.price(referenceRequest);
        if (reference.status() != PricingStatus.SUCCESS || reference.cleanPricePer100() == null) {
            return failure(
                    YieldSolveStatus.VERIFICATION_FAILED,
                    iterations,
                    point.residualAmount(),
                    null,
                    null);
        }

        BigDecimal referencePrice = reference.cleanPricePer100();
        BigDecimal referenceResidual = referencePrice.subtract(target);
        if (referenceResidual.abs().compareTo(REFERENCE_TOLERANCE) > 0) {
            return failure(
                    YieldSolveStatus.VERIFICATION_FAILED,
                    iterations,
                    point.residualAmount(),
                    referencePrice,
                    referenceResidual);
        }
        return new YieldResult(
                BigDecimal.valueOf(point.yield()),
                YieldSolveStatus.SUCCESS,
                iterations,
                point.residualAmount(),
                referencePrice,
                referenceResidual);
    }

    private static PricingRequest withYield(
            PricingRequest request, BigDecimal yield, KernelType kernelType) {
        return new PricingRequest(
                request.bond(),
                request.settlementDate(),
                yield,
                null,
                kernelType);
    }

    private static boolean isRoot(Point point) {
        return StrictMath.abs(point.residual()) < RESIDUAL_TOLERANCE;
    }

    private static boolean hasSignChange(Point first, Point second) {
        return first.residual() == 0.0
                || second.residual() == 0.0
                || (first.residual() < 0.0 && second.residual() > 0.0)
                || (first.residual() > 0.0 && second.residual() < 0.0);
    }

    private static Point closer(Point first, Point second) {
        return StrictMath.abs(first.residual()) <= StrictMath.abs(second.residual())
                ? first
                : second;
    }

    private static YieldResult failure(
            YieldSolveStatus status,
            int iterations,
            BigDecimal optimizedResidual,
            BigDecimal referencePrice,
            BigDecimal referenceResidual) {
        return new YieldResult(
                null, status, iterations, optimizedResidual, referencePrice, referenceResidual);
    }

    private record Point(double yield, double residual, BigDecimal residualAmount) {
    }
}
