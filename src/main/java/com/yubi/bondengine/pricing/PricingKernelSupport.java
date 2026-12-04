package com.yubi.bondengine.pricing;

import com.yubi.bondengine.accrual.AccruedInterestCalculator;
import com.yubi.bondengine.accrual.CouponPeriodCounts;
import com.yubi.bondengine.accrual.CouponPeriodCounter;
import com.yubi.bondengine.batch.EngineConfig;
import com.yubi.bondengine.calendar.BusinessCalendar;
import com.yubi.bondengine.cashflow.CashFlowGenerator;
import com.yubi.bondengine.daycount.DayCountRegistry;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.domain.ValidationErrorCode;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.schedule.CouponPeriod;
import com.yubi.bondengine.schedule.CouponSchedule;
import com.yubi.bondengine.schedule.CouponScheduleGenerator;
import com.yubi.bondengine.validation.BondValidator;
import com.yubi.bondengine.validation.PricingRequestValidator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public final class PricingKernelSupport {
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal MINIMUM_DISCOUNT_BASE = new BigDecimal("0.5");
    private static final BigDecimal MAXIMUM_DISCOUNT_BASE = new BigDecimal("2.0");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final int OUTPUT_SCALE = 10;

    private final EngineConfig config;
    private final DayCountRegistry dayCountRegistry;
    private final Function<String, BusinessCalendar> calendarProvider;
    private final CouponPeriodCounter couponPeriodCounter;
    private final CouponScheduleGenerator scheduleGenerator;
    private final CashFlowGenerator cashFlowGenerator;
    private final AccruedInterestCalculator accruedInterestCalculator;
    private final PricingRequestValidator requestValidator;

    public PricingKernelSupport(
            EngineConfig config,
            DayCountRegistry dayCountRegistry,
            Function<String, BusinessCalendar> calendarProvider) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.dayCountRegistry = Objects.requireNonNull(
                dayCountRegistry, "dayCountRegistry must not be null");
        this.calendarProvider = Objects.requireNonNull(
                calendarProvider, "calendarProvider must not be null");
        this.couponPeriodCounter = new CouponPeriodCounter(dayCountRegistry);
        this.scheduleGenerator = new CouponScheduleGenerator(config);
        this.cashFlowGenerator = new CashFlowGenerator(dayCountRegistry);
        this.accruedInterestCalculator = new AccruedInterestCalculator(
                couponPeriodCounter, dayCountRegistry);
        this.requestValidator = new PricingRequestValidator(new BondValidator());
    }

    public PreparedPricing prepare(PricingRequest request) {
        validateRequest(request);
        if (request.yield() == null) {
            throw new PricingFailureException(
                    ValidationErrorCode.MISSING_FIELD.name(),
                    "Periodic coupon-yield pricing requires a yield input");
        }

        Bond bond = request.bond();
        int effectiveFrequency = bond.couponFrequency() == 0
                ? config.zeroCompoundingFrequency()
                : bond.couponFrequency();
        BigDecimal discountBase = ONE.add(
                request.yield().divide(BigDecimal.valueOf(effectiveFrequency), MathContext.DECIMAL128),
                MathContext.DECIMAL128);
        if (discountBase.signum() <= 0) {
            throw new PricingFailureException(
                    "INVALID_DISCOUNT_BASE", "Discount base x must be positive");
        }
        if (discountBase.compareTo(MINIMUM_DISCOUNT_BASE) < 0
                || discountBase.compareTo(MAXIMUM_DISCOUNT_BASE) > 0) {
            throw new PricingFailureException(
                    "INVALID_DISCOUNT_BASE",
                    "Discount base x must be within BigDecimalMath's supported range [0.5, 2.0]");
        }

        BusinessCalendar calendar = Objects.requireNonNull(
                calendarProvider.apply(bond.calendarId()),
                "calendarProvider returned null for " + bond.calendarId());
        CouponSchedule schedule = scheduleGenerator.generate(bond, calendar);
        CouponPeriodCounts counts = couponPeriodCounter.count(
                bond, schedule, request.settlementDate());
        BigDecimal fractionalExponent = counts.dscDays()
                .divide(counts.eDays(), MathContext.DECIMAL128);

        int firstFuturePeriodIndex = findPeriodIndex(schedule, counts.nextCouponDate());
        BigDecimal[] amountsByPeriod = new BigDecimal[
                schedule.periods().size() - firstFuturePeriodIndex];
        Arrays.fill(amountsByPeriod, BigDecimal.ZERO);

        List<CashFlow> futureCashFlows = cashFlowGenerator.generateFuture(request, schedule);
        for (CashFlow cashFlow : futureCashFlows) {
            int scheduleIndex = findPeriodIndex(schedule, cashFlow.unadjustedDate());
            int periodOffset = scheduleIndex - firstFuturePeriodIndex;
            if (periodOffset < 0 || periodOffset >= amountsByPeriod.length) {
                throw new IllegalStateException(
                        "Future cash flow is outside the remaining coupon-period grid");
            }
            amountsByPeriod[periodOffset] = cashFlow.total();
        }

        BigDecimal accrued = accruedInterestCalculator.calculate(
                bond, schedule, request.settlementDate());
        return new PreparedPricing(
                bond.bondId(), request.yield(), discountBase, fractionalExponent, accrued,
                effectiveFrequency, amountsByPeriod);
    }

    public OptimizedPricingInput prepareOptimized(PricingRequest request) {
        PreparedPricing prepared = prepare(request);
        double[] amounts = new double[prepared.periodAmounts().length];
        for (int index = 0; index < amounts.length; index++) {
            amounts[index] = prepared.periodAmounts()[index].doubleValue();
        }
        return new OptimizedPricingInput(
                prepared.bondId(),
                prepared.yieldValue().doubleValue(),
                prepared.discountBase().doubleValue(),
                prepared.fractionalExponent().doubleValue(),
                prepared.accruedInterest().doubleValue(),
                prepared.effectivePeriodFrequency(),
                amounts,
                prepared);
    }

    public PricingResult success(
            String bondId, BigDecimal yield, BigDecimal dirtyPrice, BigDecimal accruedInterest) {
        BigDecimal roundedAccrued = accruedInterest.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN);
        BigDecimal roundedDirty = dirtyPrice.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN);
        BigDecimal roundedClean = dirtyPrice.subtract(accruedInterest)
                .setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN);
        return new PricingResult(
                bondId,
                PricingStatus.SUCCESS,
                roundedClean,
                roundedDirty,
                roundedAccrued,
                yield,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    public PricingResult optimizedSuccess(OptimizedPricingInput input, double dirtyPrice) {
        return success(
                input.bondId(),
                BigDecimal.valueOf(input.yieldValue()),
                BigDecimal.valueOf(dirtyPrice),
                BigDecimal.valueOf(input.accruedInterest()));
    }

    public PricingResult optimizedSuccess(
            OptimizedPricingInput input, BigDecimal dirtyPrice) {
        PreparedPricing prepared = input.preparedPricing();
        return success(
                prepared.bondId(),
                prepared.yieldValue(),
                dirtyPrice,
                prepared.accruedInterest());
    }

    public PricingResult failure(PricingRequest request, PricingFailureException exception) {
        String bondId = request == null || request.bond() == null ? null : request.bond().bondId();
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
                exception.errorCode(),
                exception.getMessage());
    }

    private void validateRequest(PricingRequest request) {
        ValidationResult validation = requestValidator.validate(request);
        if (validation.valid()) {
            return;
        }
        ValidationError error = validation.errors().stream()
                .filter(item -> item.code() == ValidationErrorCode.YIELD_OUT_OF_RANGE)
                .findFirst()
                .orElse(validation.errors().get(0));
        throw new PricingFailureException(error.code().name(), error.message());
    }

    private static int findPeriodIndex(CouponSchedule schedule, java.time.LocalDate couponDate) {
        for (int index = 0; index < schedule.periods().size(); index++) {
            CouponPeriod period = schedule.periods().get(index);
            if (period.unadjustedDate().equals(couponDate)) {
                return index;
            }
        }
        throw new IllegalStateException("Coupon date is missing from its schedule: " + couponDate);
    }

    public record PreparedPricing(
            String bondId,
            BigDecimal yieldValue,
            BigDecimal discountBase,
            BigDecimal fractionalExponent,
            BigDecimal accruedInterest,
            int effectivePeriodFrequency,
            BigDecimal[] periodAmounts) {
    }

    public record OptimizedPricingInput(
            String bondId,
            double yieldValue,
            double discountBase,
            double fractionalExponent,
            double accruedInterest,
            int effectivePeriodFrequency,
            double[] periodAmounts,
            PreparedPricing preparedPricing) {
    }
}
