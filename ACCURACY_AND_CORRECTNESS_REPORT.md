# Yubi Bond Engine Accuracy and Correctness Report

## Current status: post-correction 100,000-case validation

After the approved OptimizedKernel precision extension and 30E/360 negative-DSC
correction, plus the approved DV01 magnitude correction, the unchanged
100,000-case dataset was rerun against the independent 70-digit Decimal
reference. ReferenceKernel and OptimizedKernel each priced all 96,000 valid
supported cases (100% coverage). All clean, dirty, and accrued outputs are
within `1e-8`; maximum absolute error is
`5e-11` for ReferenceKernel and `5.842717291e-10` for OptimizedKernel.
All 288,000 fields from jointly priced cases have kernel parity within `1e-8`
(maximum difference `6e-10`). The >99% accuracy target is met, including
all valid cases in the denominator. The 4,000 intentionally invalid or
unsupported cases were correctly rejected.

The 11 formerly rejected 30E/360 cases are now accepted. The risk calculators
preserve negative signed duration but apply absolute value when constructing
the documented positive-magnitude DV01. The exact IDs, full inputs, 80-digit
Decimal prices, and pre-fix risk intermediates are retained in
[`data/validation/heavy/remaining_risk_failure_intermediates.csv`](data/validation/heavy/remaining_risk_failure_intermediates.csv).
The approved correction changes DV01 sign semantics only for negative-duration
cash flows; pricing formulas, day-count convention, and API fields are
unchanged.

The full current metrics, hashes, run summaries, and reproduction commands are
in [`data/validation/heavy/HEAVY_ACCURACY_REPORT.md`](data/validation/heavy/HEAVY_ACCURACY_REPORT.md).
The detailed failure mechanism and proposed tests are in
[`data/validation/heavy/HEAVY_VALIDATION_FAILURE_ANALYSIS.md`](data/validation/heavy/HEAVY_VALIDATION_FAILURE_ANALYSIS.md).

## Historical executive summary (pre-precision correction)

The original 5,000-case validation had **70.1% valid-input coverage**: 3,505 rows
priced and 1,495 valid regular-schedule rows were incorrectly rejected by an
end-of-month validation mismatch. The validator correction now accepts all
5,000. The per-row classification, inputs, initial kernel outcomes, corrected
outcomes, and explanations are in
[`data/validation/independent_5000_classification.csv`](data/validation/independent_5000_classification.csv).

On a separate 5,000-case dataset priced by both kernels and compared with an
independent 70-digit Python `Decimal` reference, `ReferenceKernel` met both
absolute-error thresholds for every output field. `OptimizedKernel` did not:
99.1867% of fields were within `1e-8`, below the 99.9% target, and maximum
absolute error was `0.0651425879698`. Kernel parity was also 99.1867%, not 100%.
The largest discrepancy is on a price around `5.9e12`; changing the numerical
path to address it needs approval.

The authorized structural fixes (EOM validation and bounded parallel submission)
are implemented. No pricing formula, day-count formula, schedule-generation
mathematics, rounding rule, golden value, or API contract was changed.

## 1. Original 5,000-case classification

The original dataset contains only regular, maturity-anchored schedules and
supported parameter values. It includes no genuinely unsupported or invalid
inputs. Each row was assessed against the generated schedule and supported
conventions, rather than treating the original rejection as proof of
unsupportedness.

| Classification | Cases | Explanation |
|---|---:|---|
| Valid supported input | 3,505 | Both kernels accepted these before and after the fix. |
| Genuinely unsupported input | 0 | No unsupported stubs or conventions in this dataset. |
| Incorrectly rejected valid input | 1,495 | `endOfMonth=true`, maturity day 15; rejected as `UNSUPPORTED_STUB` before the fix. |
| Invalid input correctly rejected | 0 | All generated inputs satisfy the validation constraints. |
| Other validation/implementation defect | 0 | The observed defect is counted above as incorrect rejection, not double-counted. |

Before correction, each kernel accepted 3,505/5,000 (70.1%) and rejected
1,495/5,000 (29.9%) with `UNSUPPORTED_STUB`. After correction, each accepted
5,000/5,000 (100%). All 1,495 false rejections shared the same cause: the
validator treated any `endOfMonth=true` as requiring a month-end maturity,
whereas the schedule generator applied EOM rolling only when maturity itself
was month-end. The affected maturities were non-month-end, day 15.

The classification CSV has one row for every case ID and records the parameters,
both kernels' initial statuses/error codes, both post-fix statuses, and the
case-specific explanation.

## 2. Changes made and expected impact

| Change | Status and scope | Expected/measured impact | Verification |
|---|---|---|---|
| Align `BondValidator.scheduledDate()` with generator EOM eligibility | Implemented; validator applies EOM rolling only for month-end maturity | Corrected the 1,495 false rejections; no change to generated schedule dates or pricing formulas | Added schedule/validator regressions for month-end and non-month-end maturity, leap February, annual/semiannual/quarterly frequency, forward/backward schedules, and 1/5/50-year terms; all pass |
| Bound parallel chunk submission | Implemented with an `ExecutorCompletionService` sliding window of `2 * workers`; preserves result order and propagates worker errors | Prevents submitting all chunks at once; successful results retain existing order | Blocking-executor test verifies only `2 * workers` submissions occur while workers are held; final suite passes |
| Fix unknown-day-count error mapping | Proposed only; not changed | Would return `UNSUPPORTED_CONVENTION` instead of current `INVALID_ENUM`; externally visible API/validation code change | Add REST and CSV contract tests after approval |
| Add explicit unsupported ex-coupon behavior | Proposed only; not changed | Requires a request/input representation and a defined error response; current DTO/request has no ex-coupon field | Define API and CSV representation, then add REST, CSV, and validation tests |
| Define header-only batch behavior | Proposed only; not changed | Would prevent the default elasticity stage from failing when there is no target bond; output semantics need definition | Add empty/header-only batch integration test after deciding whether to emit empty elasticity output or skip it |
| Report duplicate bond IDs | Proposed only; not changed | Would make duplicate input IDs visible in run summary; summary schema change needs approval | Add duplicate-ID batch test and summary-schema assertion after choosing the representation |
| Improve extreme-value `OptimizedKernel` numerical accuracy | Approval required; not changed | Necessary to meet absolute accuracy and parity targets on very large prices | Add the full Decimal-reference cases as regression gates and rerun golden, parity, and scale suites after approval |

### End-of-month regression coverage

The correction is deliberately in validation, not schedule generation. Regression
tests confirm that a month-end maturity rolls all schedule dates to month-end,
while a day-15 maturity remains day-15 even with `endOfMonth=true`. The new
checks cover leap-year February 29 and different frequencies, compare the
validator's accepted schedule dates with generated dates in both directions,
and exercise short and long terms.

### Bounded parallel submission

`BatchProcessor` now submits at most `2 * workers` chunks before consuming a
completion and submitting more. The regression test blocks both worker threads
and verifies the executor has received exactly four submissions with two
workers; after release, it verifies all records complete. This tests the
submission window itself rather than a racing count of executor wrapper tasks.

## 3. Independent numerical validation

### Method

The expanded accuracy sample is separate from the original classification set.
It contains 5,000 deterministic cases (seed `20261205`). The independent
reference uses Python's standard-library `Decimal` at 70-digit precision and a
direct discounted-cash-flow calculation with independently generated coupon
dates and day-count fractions. The test inputs exercise:

- All six supported day-count values.
- Frequencies 0, 1, 2, and 4 (1,250 cases each).
- Negative, zero, near-zero, and positive yields (1,667 negative, 17 zero,
  3,316 positive).
- Coupon rates from zero to 100%, short through 50-year terms, leap dates,
  month-end dates, premium/discount prices, and very large/small prices.
- 1,469 month-end maturities and 102 leap-day settlements.

The API output is serialized to 10 decimal places. Absolute errors below should
therefore be read against that output precision as well as the kernel
calculation. Relative maximum error is 1 for both kernels because tiny
theoretical prices can serialize to zero; absolute error and the explicit
threshold counts are more informative for those cases.

### Results

Each successful case contributes clean price, dirty price, and accrued
interest, for 15,000 compared fields per kernel. No cases failed in this
expanded run: accepted-input coverage was 5,000/5,000 for each kernel.

| Metric | ReferenceKernel | OptimizedKernel |
|---|---:|---:|
| Maximum absolute error | `4.999930155e-11` | `0.0651425879698` |
| Mean absolute error | `2.166635643e-11` | `0.00001277066015` |
| 95th percentile absolute error | `4.659564513e-11` | `4.794520548e-11` |
| 99th percentile absolute error | `4.931506849e-11` | `3.016190746e-9` |
| Maximum relative error | `1` | `1` |
| Fields within `1e-8` | 15,000/15,000 (100%) | 14,878/15,000 (99.1867%) |
| Fields within `1e-10` | 15,000/15,000 (100%) | 14,730/15,000 (98.2%) |

`OptimizedKernel` has at least one field beyond `1e-8` in 61 of 5,000 cases.
The worst discrepancy is case `ACC-3432`: the optimized clean price is
`5916287393961.4082465753`, versus `5916287393961.473389163269785...` from
the Decimal reference (absolute error `0.0651425879698`). The corresponding
dirty-price difference is also about `0.06514`. This is not remedied by
weakening tolerances, excluding those cases, or changing expected values.

Kernel parity over the same 15,000 fields:

- Within `1e-8`: 14,878/15,000 (99.1867%); target is 100%.
- Maximum absolute difference: `0.0651425880`.
- 95th and 99th percentile differences: `0` and `3.0e-9`.

The numerical acceptance target is therefore **not met** for `OptimizedKernel`
or kernel parity. `ReferenceKernel` meets its measured absolute-error targets.
The data demonstrates full valid-input coverage for this sample, but does not
establish that every possible valid bond input is covered.

### Numerical-path investigation (no code changed)

The worst case is a 50-year, quarterly bond (200 total periods, about 190
remaining at settlement) with yield `-0.472774`, coupon rate `0.7658`, and
discount base `x = 0.8818065`. In
[`OptimizedKernel.java`](src/main/java/com/yubi/bondengine/pricing/optimized/OptimizedKernel.java),
the initial fractional discount factor is computed with `StrictMath.pow`, then
repeatedly divided by `x` while cash-flow present values are accumulated in a
`double`. [`PricingKernelSupport.java`](src/main/java/com/yubi/bondengine/pricing/PricingKernelSupport.java)
also converts each prepared cash flow, yield, discount base, exponent, and
accrued amount from `BigDecimal` to `double`; the result is converted back
using `BigDecimal.valueOf`. In contrast,
[`ReferenceKernel.java`](src/main/java/com/yubi/bondengine/pricing/reference/ReferenceKernel.java)
performs discounting and accumulation using `BigDecimal` with
`MathContext.DECIMAL128`.

This identifies the source of the observed divergence as the optimized
double-precision calculation on long, negative-yield, high-price cases, rather
than the EOM fix or a changed day-count convention. At the worst-case price
scale (`~5.9e12`), a binary64 ULP is about `9.77e-4`, already much larger than
the requested `1e-8` absolute tolerance; repeated discount-factor division and
summation can accumulate further error. API serialization is not sufficient to
explain the `0.06514` difference.

The smallest correctness-first candidate is an adaptive high-precision
calculation path for cases where a conservative absolute-error estimate for the
double path exceeds the `1e-8` target, keeping the existing optimized path for
well-conditioned cases. A fallback to the established BigDecimal pricing path
is a candidate, not an approved change. A representability check alone may not
be a sufficient error bound; any trigger must be demonstrated against the
entire fixed validation set and adversarial/extreme-value tests. This is
analysis only: no numerical implementation, formula, tolerance, or rounding
rule was changed.

### Reproduction files and commands

The complete inputs, Decimal reference values, both kernel outputs, and scripts
are included under [`data/validation/`](data/validation/):

- [`accuracy_5000.csv`](data/validation/accuracy_5000.csv)
- [`accuracy_5000_reference.csv`](data/validation/accuracy_5000_reference.csv)
- [`accuracy_reference_kernel_output.csv`](data/validation/accuracy_reference_kernel_output.csv)
- [`accuracy_optimized_kernel_output.csv`](data/validation/accuracy_optimized_kernel_output.csv)
- [`independent_accuracy_5000.py`](data/validation/independent_accuracy_5000.py)
- [`accuracy_metrics.py`](data/validation/accuracy_metrics.py)

Regenerate the deterministic input and reference, then compute metrics:

```shell
python data/validation/independent_accuracy_5000.py
python data/validation/accuracy_metrics.py
```

To recapture the kernel output CSVs, build the image, start the server twice
(once per kernel, on separate ports), and POST the input CSV to `/api/v1/batch`.
For example:

```shell
docker build --no-cache -t yubi-bond-engine-audit .
docker run --rm -p 18082:8080 yubi-bond-engine-audit --bond-engine.mode=server --bond-engine.kernel=REFERENCE
curl.exe -F "file=@data/validation/accuracy_5000.csv" http://localhost:18082/api/v1/batch -o data/validation/accuracy_reference_kernel_output.csv
```

Repeat with port `18083` and `--bond-engine.kernel=OPTIMIZED`, writing to
`accuracy_optimized_kernel_output.csv`. `accuracy_metrics.py` reports accepted
and failed input counts separately from numerical metrics; failed rows are not
silently treated as accurate.

## 4. Other requested audit findings

| Item | Finding |
|---|---|
| Prompt 10 bounded parallel submission | Previously unbounded across all chunks; now corrected to a `2 * workers` window and covered by a concurrency regression test. |
| `UNSUPPORTED_EX_COUPON` | No ex-coupon field exists in the DTO/domain/CSV representation and no such validation code exists. `EX_COUPON` is listed among unsupported features, but a request cannot currently identify itself as ex-coupon. Requires contract design before implementing. |
| Unknown day-count values | REST mapping and CSV enum parsing return `INVALID_ENUM`; there is no `UNSUPPORTED_CONVENTION` error code. Re-mapping would change observable errors and needs approval. |
| Header-only batch | A no-bond run cannot satisfy the configured elasticity target-bond step. Define whether to skip elasticity or emit empty output before changing batch behavior. |
| Duplicate bond IDs | The rows are priced independently; no duplicate-ID report is present in run summary. Adding one changes summary output and needs approval. |
| Documented CLI compatibility | README's documented Docker/default-batch flow and `--bond-engine.*` property examples remain compatible. Docker default batch completed successfully. The README describes a Bash-compatible shell command; PowerShell users need shell-appropriate quoting for its `$(pwd)` example. |

## 5. Verification evidence

- **Maven:** `mvn -B clean test` in the pinned Maven 3.9.9 / Temurin 21
  container: 154 tests, 0 failures, 0 errors, 0 skipped; `BUILD SUCCESS`.
  Includes 12/12 golden pricing tests, adversarial tests, kernel parity,
  deterministic parallel batch tests, and the 100k batch scale test.
- **Docker:** no-cache production image build completed; the packaged default
  batch run returned 12 rows, 8 successes, and 4 expected invalid-input
  failures (`INVALID_COUPON_RATE`, `INVALID_CURRENCY`, `INVALID_FREQUENCY`,
  `SETTLEMENT_BEFORE_ISSUE`).
- **Frontend:** 14/14 Vitest tests passed and the production TypeScript/Vite
  build passed. Vite warns that the generated 713.64 kB JavaScript chunk is
  above its 500 kB advisory threshold.
- **Performance sample:** one 10k-record Docker benchmark after warm-up, on
  Linux/WSL2 with Java 21 and 16 available processors. Reference sequential:
  2,596 records/s; reference with 2 workers: 3,897 records/s. Optimized
  sequential: 5,537 records/s; optimized with 2 workers: 7,627 records/s.
  These are single-run indicative timings, not a statistically controlled
  performance claim.

## 6. Prioritized findings and approval needed

1. **High — OptimizedKernel precision/parity:** the numeric targets fail on
   extreme prices. Do not deploy the `1e-8` acceptance claim for this range.
   Numerical-path investigation/fix is paused pending approval.
2. **Resolved — false EOM rejection:** 1,495 valid original cases are now
   accepted; all schedule and pricing formulas remain unchanged.
3. **Resolved — unbounded batch submission:** the in-flight window is now
   bounded at `2 * workers`.
4. **Contract decisions needed — unsupported conventions, ex-coupon,
   header-only batch, duplicate IDs:** each proposal changes request,
   validation, or batch-output behavior. No such changes have been made.

The final suite and packaging checks pass, but the stated overall acceptance
criteria do not: `OptimizedKernel` is below 99.9% within `1e-8`, and kernel
parity is below 100%. This report intentionally preserves those failures as
findings.
