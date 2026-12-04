package com.yubi.bondengine.api.mapper;

import com.yubi.bondengine.api.ApiRequestException;
import com.yubi.bondengine.api.dto.ApiFieldErrorDto;
import com.yubi.bondengine.api.dto.BondDto;
import com.yubi.bondengine.api.dto.CashFlowDto;
import com.yubi.bondengine.api.dto.CashFlowsResponseDto;
import com.yubi.bondengine.api.dto.DemandObservationDto;
import com.yubi.bondengine.api.dto.ElasticityCandidateDto;
import com.yubi.bondengine.api.dto.ElasticityResponseDto;
import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CashFlow;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DemandObservation;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.elasticity.DemandPipelineResult;
import com.yubi.bondengine.elasticity.LogLogOlsResult;
import com.yubi.bondengine.pricing.CashFlowAnalysis;
import com.yubi.bondengine.domain.YieldConvention;

import java.util.List;

public final class ApiMapper {
    public Bond toBond(BondDto dto) {
        if (dto == null) {
            throw invalid("bond", "MISSING_FIELD", "Bond is required");
        }
        return new Bond(
                dto.bondId(),
                dto.currency(),
                dto.faceValue(),
                dto.couponRate(),
                dto.couponFrequency() == null ? -1 : dto.couponFrequency(),
                dto.issueDate(),
                dto.firstCouponDate(),
                dto.maturityDate(),
                parse(dto.dayCount(), "dayCount", DayCountBasis.class),
                parse(dto.couponPolicy(), "couponPolicy", CouponAmountPolicy.class),
                parse(dto.yieldConvention(), "yieldConvention", YieldConvention.class),
                parse(dto.businessDayConvention(),
                        "businessDayConvention", BusinessDayConvention.class),
                dto.calendarId(),
                Boolean.TRUE.equals(dto.endOfMonth()),
                dto.redemptionPer100());
    }

    public KernelType kernel(String value, KernelType defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return parse(value, "kernel", KernelType.class);
    }

    public List<DemandObservation> observations(List<DemandObservationDto> values) {
        if (values == null) {
            throw invalid("observations", "MISSING_FIELD", "observations is required");
        }
        return values.stream()
                .map(value -> value == null
                        ? null
                        : new DemandObservation(
                                value.issueId(),
                                value.pricePer100(),
                                value.yield(),
                                value.quantity(),
                                value.observationId()))
                .toList();
    }

    public CashFlowsResponseDto cashFlows(CashFlowAnalysis analysis) {
        List<CashFlowDto> flows = analysis.futureCashFlows().stream()
                .map(this::cashFlow)
                .toList();
        var counts = analysis.couponPeriodCounts();
        return new CashFlowsResponseDto(
                flows,
                counts.previousCouponDate(),
                counts.nextCouponDate(),
                counts.aDays(),
                counts.eDays(),
                counts.dscDays(),
                analysis.accruedInterestPer100());
    }

    public ElasticityResponseDto elasticity(
            LogLogOlsResult model, List<DemandPipelineResult> results) {
        return new ElasticityResponseDto(
                model.alpha(),
                model.beta(),
                model.rSquared(),
                model.n(),
                results.stream()
                        .map(result -> new ElasticityCandidateDto(
                                result.candidateYield(),
                                result.cleanPricePer100(),
                                result.expectedQuantity(),
                                result.expectedProceeds()))
                        .toList());
    }

    private CashFlowDto cashFlow(CashFlow flow) {
        return new CashFlowDto(
                flow.unadjustedDate(),
                flow.paymentDate(),
                flow.accrualStart(),
                flow.accrualEnd(),
                flow.couponAmount(),
                flow.principalAmount(),
                flow.total());
    }

    private static <E extends Enum<E>> E parse(String value, String field, Class<E> type) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            throw invalid(field, "INVALID_ENUM", "Unsupported " + field + " value: " + value);
        }
    }

    private static ApiRequestException invalid(String field, String code, String message) {
        return new ApiRequestException(List.of(new ApiFieldErrorDto(field, code, message)));
    }
}
