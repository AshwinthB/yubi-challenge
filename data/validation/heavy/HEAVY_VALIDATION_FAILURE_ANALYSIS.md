# Heavy Validation Failure Analysis — Post-correction Follow-up

## Current status after approved corrections

The approved OptimizedKernel precision extension, 30E/360 negative-DSC
correction, and positive-magnitude DV01 correction were implemented and
validated. The previous 2,745 numerical failures, 64 30E/360 rejections, and
11 post-price risk failures no longer occur. Reference and optimized kernels
each priced all 96,000 intended-valid cases; all accepted outputs are within
`1e-8`, and all jointly priced kernel outputs are within `1e-8` of each other.
Current accuracy and coverage are detailed in
[`HEAVY_ACCURACY_REPORT.md`](HEAVY_ACCURACY_REPORT.md).

### The 11 previously rejected valid inputs

The 11 case IDs below are regular, supported `THIRTY_E_360` inputs that failed
before the DV01 correction. Both pricing paths reached post-price risk
calculation, then failed with
`INVALID_REQUEST: dv01Per100 must be a positive magnitude`.

[`PricingEngineFacade.price()`](../../../src/main/java/com/yubi/bondengine/pricing/PricingEngineFacade.java)
computes risk after `marketPricingService.price()` returns a successful price.
`CouponPeriodCounter` computes `DSC=E-A`; for the cases below, `DSC<0` and the
convention-derived fractional exponent `w=DSC/E` is negative. The risk
calculators use `t=index+w`, making the near-coupon cash flow's time negative;
the signed modified duration and signed DV01 are then negative.
[`RiskMeasures`](../../../src/main/java/com/yubi/bondengine/risk/RiskMeasures.java)
and [`OptimizedRiskMeasures`](../../../src/main/java/com/yubi/bondengine/risk/OptimizedRiskMeasures.java)
reject negative DV01 because it is documented as a positive magnitude.
[`PricingBatchProcessor`](../../../src/main/java/com/yubi/bondengine/batch/PricingBatchProcessor.java)
maps that `IllegalArgumentException` to `INVALID_REQUEST`. The apparent pricing
rejection is therefore a downstream risk-validation failure.

The complete input parameters and 80-digit Decimal reconstructions are saved
in [`remaining_risk_failure_intermediates.csv`](remaining_risk_failure_intermediates.csv).
`A/E/DSC` are convention day counts; prices and the signed pre-fix DV01 are
per 100 face. The CSV is a fixed regression fixture, not a list of current
batch failures.

| Case ID | Yield | Freq. | A/E/DSC | First future coupon | Decimal dirty price | Signed DV01 |
|---|---:|---:|---:|---|---:|---:|
| BOND-009691 | 0.695083 | 2 | 182/180/-2 | 2042-08-31 | 122.9838235153 | -0.0000507030 |
| BOND-010409 | -0.325154 | 0 | 182/180/-2 | 2041-08-31 | 99.8030542378 | -0.0000662104 |
| BOND-016745 | -0.25 | 0 | 182/180/-2 | 2047-08-31 | 94.8591547073 | -0.0000602280 |
| BOND-020321 | 0.05 | 0 | 181/180/-1 | 2053-08-30 | 80.0109752473 | -0.0000216832 |
| BOND-036379 | 0.634337 | 2 | 181/180/-1 | 2054-08-30 | 134.2046283248 | -0.0000283024 |
| BOND-036593 | 0.0001 | 0 | 182/180/-2 | 2042-08-31 | 120.0000666650 | -0.0000666634 |
| BOND-057377 | 1 | 0 | 181/180/-1 | 2043-08-30 | 100.2255122907 | -0.0000185603 |
| BOND-065156 | 0.466168 | 4 | 91/90/-1 | 2031-05-30 | 145.7339483607 | -0.0000362563 |
| BOND-079244 | -0.247072 | 4 | 91/90/-1 | 2061-05-30 | 93.2189937251 | -0.0000275989 |
| BOND-080252 | 0 | 4 | 92/90/-2 | 2069-05-31 | 92.7777777778 | -0.0000515432 |
| BOND-084281 | -0.427262 | 0 | 181/180/-1 | 2054-08-30 | 119.8398874911 | -0.0000423324 |

### Implemented correction and verification

The approved correction applies absolute value only when constructing the
documented positive-magnitude DV01 in both risk calculators:
`abs(modifiedDuration * dirtyPrice * 1e-4)`. It preserves signed duration,
all price/day-count formulas, the `DSC=E-A` convention, and API fields. All
11 valid outputs now return; runtime impact is negligible.

`RiskAnalyticsTest` covers all 11 exact IDs through both risk calculators,
asserting negative signed duration, positive DV01 magnitude, and kernel DV01
parity. The full Maven suite passed 158 tests; frontend passed 14 tests; the
Docker image rebuilt; and both 100,000-case Docker batches completed with
96,000 successes and only the 4,000 intended invalid/unsupported rejections.
The independent Decimal analyzer reports 100% accuracy for both kernels and
100% kernel parity at `1e-8`. The existing positive-duration risk golden and
finite-difference tests also pass.

The user-requested >99% accuracy target, 100% valid-input coverage, and 100%
kernel parity target are all met on this dataset. The main residual risk is the
documented change from signed sensitivity to positive magnitude only for
negative-duration cash flows.

## Historical baseline before the approved corrections

## Historical scope and result (pre-fix)

This investigation examines every affected valid input from the 100,000-case
run: **2,745 numerical-accuracy failures** and **64 valid-input rejections**.
No production code, financial formula, convention, tolerance, golden value, or
API contract was changed.

The full case-by-case evidence is in
[`failure_intermediate_comparison.csv`](failure_intermediate_comparison.csv).
It contains all 2,809 case IDs and input parameters; the independent Decimal
expectations and recomputed intermediates; actual kernel status and outputs;
per-field absolute and relative errors; kernel trace intermediates; and, for
rejections, the exact exception and cause. The underlying Java trace is
[`failure_kernel_intermediates.csv`](failure_kernel_intermediates.csv), and
the diagnostic-only arithmetic counterfactuals are summarized in
[`intermediate_diagnostics_summary.json`](intermediate_diagnostics_summary.json).

| Affected class | Cases | ReferenceKernel | OptimizedKernel |
|---|---:|---|---|
| Numerical accuracy failure | 2,745 | Priced; agrees with Decimal within the output's 10-decimal serialization scale | Priced; clean and dirty price exceed `1e-8` absolute error |
| Valid supported input rejected | 64 | Rejected before kernel calculation with `INVALID_REQUEST` | Rejected before kernel calculation with `INVALID_REQUEST` |

The numerical failures are all among 95,936 priced valid cases. The other 64
are preparation failures, not numerical comparisons. In the numerical set,
accrued interest remains within tolerance; the misses are clean and dirty
prices. The maximum ReferenceKernel-versus-Decimal error in this set is
`4.999681390674183769876311028e-11`. The trace's actual ReferenceKernel and
OptimizedKernel dirty values match the saved batch results exactly for all
2,745 priced rows.

## 1. Historical OptimizedKernel numerical errors

### Observed source and failure mechanism

The optimized preparation path converts prepared cash flows, yield, discount
base, fractional exponent, and accrued interest from `BigDecimal` to
`double` in
[`PricingKernelSupport.prepareOptimized()`](../../../src/main/java/com/yubi/bondengine/pricing/PricingKernelSupport.java#L123).
[`OptimizedKernel.price()`](../../../src/main/java/com/yubi/bondengine/pricing/optimized/OptimizedKernel.java#L29)
then calculates the first factor with `StrictMath.pow`, repeatedly divides
that factor by the discount base, and accumulates discounted cash flows in a
`double`. The traced runtime inputs and intermediate factors are present for
every priced failure in the comparison CSV.

This is finite-precision error amplified by large present values, not evidence
of a negative/zero discount base, a failed exponent calculation, or
cancellation between positive and negative cash flows. Near the supported
lower yield boundary, long-dated present values become very large. Binary64
rounding and accumulation then produce errors much greater than the fixed
absolute tolerance, even when the relative error is tiny. At the worst case's
price magnitude, binary64 spacing is `32`, so `1e-8` absolute agreement is
not representable in the optimized result.

### Worst case

`BOND-066654` is a 50-year annual bond at yield `-0.499999`. The independent
70-digit Decimal result and ReferenceKernel output are
`235358919324091795.1427410464...`; OptimizedKernel returns
`235358919324091170.0000000000`. The absolute error is
`625.1427410463529469...`, while the relative error is approximately
`2.6561e-15`. The trace has discount base `0.500001`, fractional exponent
`1`, 50 future cash flows, and a binary64 ULP of `32`. The full row, including
the logarithm, fractional discount factor, first/last discount factors, and
both kernels' intermediate results, is in the comparison CSV.

Of the 2,745 numerical failures, 2,629 have yields below `-0.25` and 1,877
have 50-year terms. The worst 100 are dominated by clean/dirty price errors;
73 are annual, 17 semiannual, and 10 zero-coupon bonds.
For all 2,745, the maximum price error relative to the larger absolute price
is between `1.0249e-18` and `1.1458e-14` (median `2.2487e-15`; 99th
percentile `8.0985e-15`). These errors are immaterial as a proportion of the
large prices involved, but materially fail the specified absolute tolerance.

### Diagnostic counterfactuals

These are offline diagnostics over the **already-failing 2,745-case subset**,
not production changes or complete candidate implementations:

| Dirty-price calculation | Cases within `1e-8` | Maximum absolute error | Mean absolute error |
|---|---:|---:|---:|
| Current OptimizedKernel | 0 / 2,745 | `625.1427410464` | `2.1040573749` |
| Kahan sum, same binary64 inputs and factors | 6 / 2,745 | `655.1427410464` | `2.1259249515` |
| Recompute each factor with `StrictMath.pow`, keep binary64 inputs and sum | 67 / 2,745 | `812.9296976121` | `3.4066346858` |

Neither summation compensation nor replacing the discount-factor recurrence
alone resolves the problem. In fact, each increased the maximum and mean
absolute errors in this selected set. These measurements do not identify a
single sufficient numerical fix; they do show that a local Kahan-sum or
direct-`pow` change is not enough to meet the overall accuracy target.

### Smallest proposed correction and regression tests

The smallest plausible correction that addresses the observed cause is to
retain higher-precision arithmetic through optimized discount-factor
calculation and dirty-price accumulation, rather than converting the pricing
path to binary64. The reference path's existing decimal-math utilities may be
reused or adapted, subject to a performance review. Keep the existing formula,
cash-flow schedule, output scale, rounding mode, and API unchanged. This is a
pricing-arithmetic change. This pre-approval proposal was later implemented;
current results are recorded above.

Regression coverage should include the exact worst case; all 2,745 currently
failing inputs; the supported negative-yield boundary and nearest accepted
values; invalid values just below the boundary; 30- and 50-year terms; very
large and very small prices; high and low coupons; all supported frequencies;
and kernel parity.
Verify clean, dirty, and accrued fields independently against the Decimal
oracle at absolute tolerance `1e-8`, and measure runtime to ensure the
optimized path's performance impact is understood.

## 2. Historical analysis of the 64 valid `THIRTY_E_360` rejections

### Exact rejection point and calculations

All 64 rows are valid regular-schedule inputs classified as
`THIRTY_E_360`. Both kernels fail before reaching their pricing calculations,
with:

```text
INVALID_REQUEST: Coupon-period day counts must be non-negative
```

In the 30E/360 branch of
[`CouponPeriodCounter`](../../../src/main/java/com/yubi/bondengine/accrual/CouponPeriodCounter.java#L80),
the implementation calculates accrued days `A` using the convention's day
count from previous coupon date (PCD) to settlement, assigns
`E = 360 / frequency`, and calculates `DSC = E - A`.
[`CouponPeriodCounts`](../../../src/main/java/com/yubi/bondengine/accrual/CouponPeriodCounts.java#L24)
rejects a negative `DSC`. For these rows, `A` is 91 or 92 for quarterly
periods with `E=90`, or 181 or 182 for semiannual periods with `E=180`; thus
every `DSC` is -1 or -2. This common preparation failure explains why
ReferenceKernel and OptimizedKernel reject the exact same inputs.

For example, `BOND-001100` is quarterly, has PCD `2062-02-28`, settlement
`2062-05-29`, and next coupon date `2062-05-30`. The independent 30E/360
calculation yields `A=91`; the implementation sets `E=90`, hence `DSC=-1`.
The 70-digit oracle independently computes expected dirty price
`961.0686238346863785...`, clean price `949.0560171680197118...`, and accrued
interest `12.0126066666666666...`; the engine produces no price because
construction is rejected. All 64 rows include the independently computed
schedule, day counts, expected prices, and matching engine errors in the
comparison CSV.

This is a day-count/schedule-period consistency defect, not an independent
reference failure and not an unsupported-input classification. The oracle can
price each case using the generated regular coupon schedule; both production
kernels fail at the shared period-count validation.

### Smallest proposed correction and regression tests

For this convention, derive the full coupon-period `E` consistently with the
30E/360 day-count convention over PCD-to-next-coupon dates, then derive
`DSC = E - A`, rather than assuming every calendar coupon period has exactly
`360 / frequency` convention days. For `BOND-001100`, that means checking the
convention's full-period count for `2062-02-28` to `2062-05-30`, not changing
or clamping `A`. This pre-approval proposal was superseded by the approved
implementation that allows the explicitly specified negative `DSC=E-A` for
30/360 conventions; it does not replace the specified `E=360/frequency` rule.

Before any such change, verify the intended 30E/360 treatment against the
project's convention specification and existing golden values. Regression
tests should cover the 64 recorded rows; month-end and non-month-end PCD/NCD;
February in leap and non-leap years; quarterly and semiannual periods;
settlement at PCD, between PCD/NCD, and at NCD; and the invariant
`A + DSC = E` with non-negative counts. Run existing golden tests and the
full independent 30E/360 subset without changing expected values or
tolerances.

## 3. Independent-reference and classification assessment

No evidence indicates an independent-reference defect in these failures:

- For the 2,745 priced numerical rows, ReferenceKernel's output agrees with
  the independently computed 70-digit Decimal values to within
  `4.999681390674183769876311028e-11` across the measured fields.
- The traced ReferenceKernel dirty-price values match the persisted batch
  results for all 2,745 rows; the OptimizedKernel trace also matches all
  persisted outputs.
- For the 64 rejections, the independent oracle's schedule and day-count
  recomputation produces finite values while both kernels report the same
  pre-pricing validation exception. The discrepancy is therefore the
  implementation's period-count construction/validation path.

The 64 cases were classified as valid-input coverage failures and the 2,745
cases as numerical-accuracy failures in the original run. None were removed,
reclassified, or omitted from that denominator. The post-correction 100,000-
case metrics and reproducible commands are in
[`HEAVY_ACCURACY_REPORT.md`](HEAVY_ACCURACY_REPORT.md).

## Evidence files

- [`failure_intermediate_comparison.csv`](failure_intermediate_comparison.csv) — all 2,809 affected cases, inputs, expectations, outcomes, errors, and intermediates.
- [`failure_kernel_intermediates.csv`](failure_kernel_intermediates.csv) — Java trace of both kernels for priced cases and the common preparation failure for rejected cases.
- [`intermediate_diagnostics_summary.json`](intermediate_diagnostics_summary.json) — actual/Kahan/direct-`pow` counterfactual metrics.
- [`failure_trace_input.csv`](failure_trace_input.csv) — the exact 2,809-case JVM trace input.
- [`analyze_failure_intermediates.py`](analyze_failure_intermediates.py) — regenerates the joined case analysis and diagnostic summary from the saved trace and batch outputs; run with `python .\data\validation\heavy\analyze_failure_intermediates.py`.
- [`HEAVY_ACCURACY_REPORT.md`](HEAVY_ACCURACY_REPORT.md) — original 100,000-case results, acceptance assessment, and reproducibility instructions.
- [`analyze_remaining_risk_failures.py`](analyze_remaining_risk_failures.py) and [`remaining_risk_failure_intermediates.csv`](remaining_risk_failure_intermediates.csv) — reproducible pre-fix inputs and risk intermediates for the 11-case regression set.
