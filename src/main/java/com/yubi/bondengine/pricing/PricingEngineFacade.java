package com.yubi.bondengine.pricing;

import com.yubi.bondengine.accrual.AccruedInterestCalculator;
import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.cashflow.CashFlowGenerator;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.elasticity.DemandElasticityPipeline;
import com.yubi.bondengine.elasticity.DemandPipelineResult;
import com.yubi.bondengine.elasticity.LogLogOlsResult;
import com.yubi.bondengine.marketdata.MarketDataSnapshot;
import com.yubi.bondengine.marketdata.MarketPricingService;
import com.yubi.bondengine.pricing.optimized.OptimizedKernel;
import com.yubi.bondengine.pricing.reference.ReferenceKernel;
import com.yubi.bondengine.risk.OptimizedRiskCalculator;
import com.yubi.bondengine.risk.RiskCalculator;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;
import com.yubi.bondengine.yieldsolver.YieldResult;
import com.yubi.bondengine.yieldsolver.YieldSolver;

import java.time.LocalDate;
import java.util.Objects;
import java.util.function.Function;

/**
 * Coordinates the existing pricing, market-data, cash-flow and risk components.
 */
public final class PricingEngineFacade {
    private final PricingKernelSupport support;
    private final OptimizedKernel optimizedKernel;
    private final ReferenceKernel referenceKernel;
    private final YieldSolver yieldSolver;
    private final RiskCalculator referenceRiskCalculator;
    private final OptimizedRiskCalculator optimizedRiskCalculator;
    private final CouponPeriodCounter couponPeriodCounter;
    private final CouponScheduleGenerator scheduleGenerator;
    private final CashFlowGenerator cashFlowGenerator;
    private final AccruedInterestCalculator accruedInterestCalculator;
    private final Function<String, BusinessCalendar> calendarProvider;

    public PricingEngineFacade(
            EngineConfig config,
            DayCountRegistry dayCountRegistry,
            Function<String, BusinessCalendar> calendarProvider) {
        Objects.requireNonNull(config, "config must not be null");
        Objects.requireNonNull(dayCountRegistry, "dayCountRegistry must not be null");
        this.calendarProvider = Objects.requireNonNull(
                calendarProvider, "calendarProvider must not be null");
        support = new PricingKernelSupport(config, dayCountRegistry, calendarProvider);
        optimizedKernel = new OptimizedKernel(support);
        referenceKernel = new ReferenceKernel(support);
        yieldSolver = new YieldSolver(optimizedKernel, referenceKernel);
        referenceRiskCalculator = new RiskCalculator(support);
        optimizedRiskCalculator = new OptimizedRiskCalculator(support);
        couponPeriodCounter = new CouponPeriodCounter(dayCountRegistry);
        scheduleGenerator = new CouponScheduleGenerator(config);
        cashFlowGenerator = new CashFlowGenerator(dayCountRegistry);
        accruedInterestCalculator = new AccruedInterestCalculator(
                couponPeriodCounter, dayCountRegistry);
    }

    public PricingResult price(PricingRequest request, MarketDataSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        MarketPricingService marketPricingService = new MarketPricingService(
                snapshot, optimizedKernel, referenceKernel, yieldSolver);
        PricingResult priced = marketPricingService.price(request).pricingResult();
        if (priced.status() != PricingStatus.SUCCESS || priced.yield() == null) {
            return priced;
        }

        KernelType kernel = request.kernel();
        PricingRequest riskRequest = new PricingRequest(
                request.bond(), request.settlementDate(), priced.yield(), null, kernel);
        if (kernel == KernelType.REFERENCE) {
            var risk = referenceRiskCalculator.calculate(riskRequest);
            return new PricingResult(
                    priced.bondId(),
                    priced.status(),
                    priced.cleanPricePer100(),
                    priced.dirtyPricePer100(),
                    priced.accruedPer100(),
                    priced.yield(),
                    risk.macaulayDurationYears(),
                    risk.modifiedDurationYears(),
                    risk.convexityYearsSquared(),
                    risk.dv01Per100(),
                    priced.errorCode(),
                    priced.errorMessage());
        }
        if (kernel == KernelType.OPTIMIZED) {
            var optimizedRisk = optimizedRiskCalculator.calculate(riskRequest);
            return withOptimizedRisk(priced, optimizedRisk);
        }
        throw new IllegalArgumentException("A pricing kernel must be selected");
    }

    public YieldResult solve(PricingRequest request) {
        return yieldSolver.solve(request);
    }

    public DemandPipelineResult evaluateDemand(
            Bond bond,
            LocalDate settlementDate,
            java.math.BigDecimal candidateYield,
            KernelType kernel,
            LogLogOlsResult model,
            String snapshotId) {
        return new DemandElasticityPipeline(
                referenceKernel, optimizedKernel, snapshotId)
                .evaluate(bond, settlementDate, candidateYield, kernel, model);
    }

    public CashFlowAnalysis cashFlows(Bond bond, LocalDate settlementDate) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        BusinessCalendar calendar = Objects.requireNonNull(
                calendarProvider.apply(bond.calendarId()),
                "calendarProvider returned null for " + bond.calendarId());
        var schedule = scheduleGenerator.generate(bond, calendar);
        CouponPeriodCounts counts = couponPeriodCounter.count(bond, schedule, settlementDate);
        PricingRequest request = new PricingRequest(
                bond, settlementDate, null, null, KernelType.REFERENCE);
        return new CashFlowAnalysis(
                cashFlowGenerator.generateFuture(request, schedule),
                counts,
                accruedInterestCalculator.calculate(bond, schedule, settlementDate));
    }

    private PricingResult withOptimizedRisk(
            PricingResult priced, com.yubi.bondengine.risk.OptimizedRiskMeasures risk) {
        return new PricingResult(
                priced.bondId(),
                priced.status(),
                priced.cleanPricePer100(),
                priced.dirtyPricePer100(),
                priced.accruedPer100(),
                priced.yield(),
                java.math.BigDecimal.valueOf(risk.macaulayDurationYears()),
                java.math.BigDecimal.valueOf(risk.modifiedDurationYears()),
                java.math.BigDecimal.valueOf(risk.convexityYearsSquared()),
                java.math.BigDecimal.valueOf(risk.dv01Per100()),
                priced.errorCode(),
                priced.errorMessage());
    }

}
