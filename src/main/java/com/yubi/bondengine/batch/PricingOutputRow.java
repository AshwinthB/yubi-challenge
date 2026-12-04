package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingResult;
import com.yubi.bondengine.domain.PricingStatus;
import com.yubi.bondengine.domain.ValidationError;
import com.yubi.bondengine.io.BondCsvRecord;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PricingOutputRow(
        String bondId,
        String status,
        KernelType kernel,
        LocalDate settlementDate,
        BigDecimal yield,
        BigDecimal cleanPricePer100,
        BigDecimal accruedPer100,
        BigDecimal dirtyPricePer100,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal convexity,
        BigDecimal dv01Per100,
        String yieldSource,
        String marketSnapshotId,
        String errorCode,
        String errorMessage) {

    public static PricingOutputRow from(
            BondCsvRecord input,
            KernelType kernel,
            String snapshotId,
            PricingResult result) {
        BigDecimal yield = result.yield() != null
                ? result.yield()
                : input.pricingRequest().yield();
        String yieldSource = input.pricingRequest().yield() != null
                ? "INPUT"
                : result.yield() != null ? "SOLVED" : "";
        return new PricingOutputRow(
                result.bondId(),
                result.status().name(),
                kernel,
                input.pricingRequest().settlementDate(),
                yield,
                result.cleanPricePer100(),
                result.accruedPer100(),
                result.dirtyPricePer100(),
                result.macaulayDuration(),
                result.modifiedDuration(),
                result.convexity(),
                result.dv01Per100(),
                yieldSource,
                snapshotId,
                result.errorCode(),
                result.errorMessage());
    }

    public static PricingOutputRow failed(
            BondCsvRecord input,
            KernelType kernel,
            String snapshotId,
            ValidationError error) {
        String yieldSource = input.pricingRequest().yield() != null
                ? "INPUT"
                : input.pricingRequest().marketCleanPricePer100() != null ? "SOLVED" : "";
        return new PricingOutputRow(
                input.bond().bondId(),
                PricingStatus.FAILED.name(),
                kernel,
                input.pricingRequest().settlementDate(),
                input.pricingRequest().yield(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                yieldSource,
                snapshotId,
                error.code().name(),
                error.message());
    }

    public static PricingOutputRow failed(
            BondCsvRecord input,
            KernelType kernel,
            String snapshotId,
            String errorCode,
            String errorMessage) {
        String yieldSource = input.pricingRequest().yield() != null
                ? "INPUT"
                : input.pricingRequest().marketCleanPricePer100() != null ? "SOLVED" : "";
        return new PricingOutputRow(
                input.bond().bondId(),
                PricingStatus.FAILED.name(),
                kernel,
                input.pricingRequest().settlementDate(),
                input.pricingRequest().yield(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                yieldSource,
                snapshotId,
                errorCode,
                errorMessage);
    }
}
