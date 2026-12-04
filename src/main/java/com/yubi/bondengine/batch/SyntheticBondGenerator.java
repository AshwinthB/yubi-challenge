package com.yubi.bondengine.batch;

import com.yubi.bondengine.domain.Bond;
import com.yubi.bondengine.domain.BusinessDayConvention;
import com.yubi.bondengine.domain.CouponAmountPolicy;
import com.yubi.bondengine.domain.DayCountBasis;
import com.yubi.bondengine.domain.KernelType;
import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.ValidationResult;
import com.yubi.bondengine.domain.YieldConvention;
import com.yubi.bondengine.io.BondCsvRecord;
import com.yubi.bondengine.validation.ValidationService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

public final class SyntheticBondGenerator {
    public static final long SEED = 20261204L;
    private static final LocalDate SETTLEMENT_DATE = LocalDate.of(2026, 3, 15);
    private static final int INVALID_RECORD_INTERVAL = 20;
    private static final int[] FREQUENCIES = {1, 2, 4};
    private static final DayCountBasis[] DAY_COUNTS = DayCountBasis.values();

    public List<BondCsvRecord> generate(
            int recordCount,
            KernelType kernel,
            ValidationService validationService) {
        if (recordCount < 0) {
            throw new IllegalArgumentException("recordCount must not be negative");
        }
        Objects.requireNonNull(kernel, "kernel must not be null");
        Objects.requireNonNull(validationService, "validationService must not be null");

        Random random = new Random(SEED);
        List<BondCsvRecord> records = new ArrayList<>(recordCount);
        for (int index = 0; index < recordCount; index++) {
            int frequency = FREQUENCIES[random.nextInt(FREQUENCIES.length)];
            BigDecimal couponRate = BigDecimal.valueOf(0.01 + random.nextDouble() * 0.09)
                    .setScale(8, RoundingMode.HALF_EVEN);
            BigDecimal yield = BigDecimal.valueOf(-0.02 + random.nextDouble() * 0.12)
                    .setScale(8, RoundingMode.HALF_EVEN);
            LocalDate issueDate = SETTLEMENT_DATE.minusYears(1 + random.nextInt(20));
            LocalDate maturityDate = SETTLEMENT_DATE.plusYears(1 + random.nextInt(30));
            DayCountBasis dayCount = DAY_COUNTS[random.nextInt(DAY_COUNTS.length)];
            CouponAmountPolicy couponPolicy = random.nextBoolean()
                    ? CouponAmountPolicy.FIXED_PER_PERIOD
                    : CouponAmountPolicy.ACCRUAL_BASED;
            if ((index + 1) % INVALID_RECORD_INTERVAL == 0) {
                couponRate = new BigDecimal("1.5");
            }

            Bond bond = new Bond(
                    "SYN-" + String.format(java.util.Locale.ROOT, "%06d", index + 1),
                    "USD",
                    new BigDecimal("100"),
                    couponRate,
                    frequency,
                    issueDate,
                    null,
                    maturityDate,
                    dayCount,
                    couponPolicy,
                    YieldConvention.PERIODIC_COUPON_YIELD_STREET,
                    BusinessDayConvention.UNADJUSTED,
                    "SYNTHETIC",
                    false,
                    new BigDecimal("100"));
            PricingRequest request = new PricingRequest(
                    bond, SETTLEMENT_DATE, yield, null, kernel);
            ValidationResult validation = validationService.validate(request);
            records.add(new BondCsvRecord(index + 2, bond, request, validation));
        }
        return List.copyOf(records);
    }
}
