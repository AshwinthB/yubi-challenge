# Heavy Independent Accuracy Validation

## Post-correction validation

This is the current result after the approved OptimizedKernel precision
extension, 30E/360 negative-DSC correction, and DV01 magnitude correction. The
100,000-case dataset, seed, intended classifications, and `1e-8` absolute
tolerance are unchanged. The prior sections below record the pre-correction
baseline and are historical; the output files now contain the final rerun.

| Metric | ReferenceKernel | OptimizedKernel |
|---|---:|---:|
| Intended valid cases | 96,000 | 96,000 |
| Successfully priced | 96,000 | 96,000 |
| Valid-input coverage | 100% | 100% |
| Accepted cases with all 3 fields within `1e-8` | 96,000 / 96,000 (100%) | 96,000 / 96,000 (100%) |
| Accuracy including all valid-input failures | 96,000 / 96,000 (100%) | 96,000 / 96,000 (100%) |
| Maximum absolute error (clean, dirty, accrued) | `5.0e-11` | `5.842717291e-10` |
| Mean absolute error across fields | `2.041799336e-11` | `2.069081716e-11` |
| P95 absolute error across fields | `4.657534247e-11` | `4.678270965e-11` |
| P99 absolute error across fields | `4.931506849e-11` | `4.963182214e-11` |

### Field-level accuracy

Each field has 96,000/96,000 values within `1e-8` for each kernel.

| Kernel / field | Max absolute error | Mean absolute error | P95 absolute error | P99 absolute error |
|---|---:|---:|---:|---:|
| Reference / clean | `5.0e-11` | `2.422023525e-11` | `4.742442989e-11` | `4.950615814e-11` |
| Reference / dirty | `5.0e-11` | `2.385974788e-11` | `4.737958247e-11` | `4.950248036e-11` |
| Reference / accrued | `4.983905981e-11` | `1.317382441e-11` | `4.444444444e-11` | `4.794520548e-11` |
| Optimized / clean | `5.431758387e-10` | `2.463007260e-11` | `4.775583732e-11` | `4.991304495e-11` |
| Optimized / dirty | `5.842717291e-10` | `2.426828815e-11` | `4.770625278e-11` | `4.989894453e-11` |
| Optimized / accrued | `4.983905981e-11` | `1.317382441e-11` | `4.444444444e-11` | `4.794520548e-11` |

Both kernels agree within `1e-8` for all 96,000 jointly priced cases and all
288,000 compared fields; the maximum field difference is `6e-10`. Accuracy,
coverage, and parity are 100%, exceeding the requested >99% target.

The highest remaining error is OptimizedKernel dirty price for `BOND-055000`:
`5.842717291e-10` on a price near 98,562. It is below the requested tolerance;
the worst 100 cases and all field-level errors are in
[`worst_100_cases.csv`](worst_100_cases.csv). These residuals are consistent
with finite-precision arithmetic and 10-decimal serialization, not the former
large-price instability. Maximum relative error remains 1 for very small
prices that round to zero; absolute errors and threshold counts above are the
requested acceptance measures.

All 4,000 intentionally invalid or unsupported cases were correctly rejected;
there were no valid-input implementation rejections. The 11 previously failing
30E/360 cases are now accepted. Their historical inputs, convention
intermediates, reconstructed Decimal prices, and pre-fix signed DV01 values are
preserved in
[`remaining_risk_failure_intermediates.csv`](remaining_risk_failure_intermediates.csv)
and serve as the regression set.

The final single-run batch summaries report 52,177 ms for ReferenceKernel and
27,691 ms for OptimizedKernel. These are operational elapsed times, not a
controlled benchmark.

The numerical metrics below are from the recorded post-correction 100,000-case
run; that heavy dataset was not rerun during the final submission audit. At the
time of that run, Maven passed 158 tests and frontend passed 14 tests across
3 files. A later final-audit run passed 159 Maven tests and 25 frontend tests;
the clean Maven test and package commands, frontend tests, and production build
were rerun without changing financial logic. The 11-case DV01 regression and
Docker image build are also historical results from the post-correction
validation.

Current SHA-256:

| File | SHA-256 |
|---|---|
| `heavy_cases.csv` | `03563e153085cd6cc711f4244f70b40390e4727122d317f7685cff2ee8962f19` |
| `decimal_reference.csv` | `8242a637567137073b212e0866ad2462509f0af13c5521d677571227b515f217` |
| `case_classification.csv` | `5472ca1ddee0d899ca4234693f9e8fa140aa3adb4e24378707f68396d0124baf` |
| `reference_out/pricing_results.csv` | `5274cf7fd00bec8690b91dd966e3c5a0dbc8f60937fb7f98f932245756fa6e54` |
| `optimized_out/pricing_results.csv` | `23fccc29de75d16fa5d11493605231e9930dab0e92688b4ee091714485e96b09` |
| `metrics.json` | `be7c7ede2a2ecee0d22472cd1c9f7878ecb95c4a4542044697fb86bf55da1e77` |

Reproduce the latest metrics and risk intermediates with:

```powershell
python .\data\validation\heavy\analyze_heavy_results.py
python .\data\validation\heavy\analyze_remaining_risk_failures.py
```

## Historical baseline before approved fixes

## Result

Generated and processed **100,000 reproducible cases** with a 70-digit Python
`Decimal` reference. This report uses the requested absolute tolerance of
`1e-8` and the requested acceptance target of **above 99%**. No production
source, formula, tolerance, golden value, or API contract was changed.

| Result | ReferenceKernel | OptimizedKernel |
|---|---:|---:|
| Valid supported cases generated | 96,000 | 96,000 |
| Valid cases priced | 95,936 | 95,936 |
| Valid-input coverage | 99.9333% | 99.9333% |
| Accepted output fields within `1e-8` | 287,808 / 287,808 (100%) | 282,322 / 287,808 (98.0939%) |
| Field accuracy, counting failed valid inputs as misses | 287,808 / 288,000 (99.9333%) | 282,322 / 288,000 (98.0271%) |
| Case accuracy, counting failed valid inputs as misses | 95,936 / 96,000 (99.9333%) | 93,191 / 96,000 (97.0740%) |
| Meets above-99% accuracy target | **Yes** | **No** |

Coverage and accuracy are reported separately. Both kernels rejected the same
64 valid supported cases before producing prices; these are counted as coverage
misses and as inaccurate for denominator-inclusive accuracy. They are neither
reclassified as invalid nor removed from the results.

## Dataset and classifications

Seed: `20261205`. Generated rows:

| Classification | Cases | Engine outcome |
|---|---:|---|
| Valid supported | 96,000 | 95,936 priced; 64 rejected with `INVALID_REQUEST` by both kernels |
| Intentionally unsupported regular-schedule stub | 2,000 | 2,000 correctly rejected as `UNSUPPORTED_STUB` by both |
| Intentionally invalid input | 2,000 | 2,000 correctly rejected by both; zero classification mismatches |

Valid case coverage includes all six supported day-count conventions (about
16,000 each), all frequencies (0, 1, 2, and 4; about 24,000 each), fixed and
accrual-based coupon policies, and terms of 1, 2, 5, 10, 30, and 50 years.
Yields include negative, zero, positive, near-zero, and both supported
boundaries: minimum `-0.5`, maximum `1.0`. There are 25,105 month-end maturities
and 336 leap-day settlements among the valid cases. Coupon rates include zero,
near-zero, high values, and the maximum supported rate of 1.0; face values and
redemptions vary across the configured generator ranges.

The 64 implementation rejections are all `THIRTY_E_360` schedule/settlement
combinations that fail with `Coupon-period day counts must be non-negative`.
For example, `BOND-001100` has a regular quarterly schedule, settlement
2062-05-29, previous coupon 2062-02-28, and next coupon 2062-05-30. Under 30E/360,
the accrued count is 91 while the configured quarterly `E` is 90, so the
calculated DSC becomes negative and the shared period-count validation rejects
the request. This is a valid regular schedule using a supported convention;
the failure is an implementation/convention interaction, not an unsupported
stub or invalid input. All 64 rows and both error messages are in
[`valid_input_rejections.csv`](valid_input_rejections.csv).

Invalid cases use coupon rates above the supported maximum, frequency 3,
yields above the supported range, or an invalid currency code. Unsupported
cases shift the issue date off the regular schedule. Their expected and actual
classes/error codes are preserved in
[`case_classification.csv`](case_classification.csv) and
[`case_results.csv`](case_results.csv).

## Accuracy versus 70-digit reference

Each priced valid case contributes clean price, dirty price, and accrued
interest. The API/batch result values are rounded to 10 decimal places; the
oracle remains at 70-digit Decimal precision. Error percentiles below are over
the 287,808 output fields successfully priced by that kernel. Failed valid rows
are separately counted in the denominator-inclusive accuracy above.

### ReferenceKernel

| Field | Max absolute error | Mean absolute error | P95 absolute error | P99 absolute error | Within `1e-8` |
|---|---:|---:|---:|---:|---:|
| Clean | `5.0e-11` | `2.422119405e-11` | `4.742557862e-11` | `4.950782668e-11` | 95,936 / 95,936 |
| Dirty | `5.0e-11` | `2.385832268e-11` | `4.738497502e-11` | `4.950292457e-11` | 95,936 / 95,936 |
| Accrued | `4.983905981e-11` | `1.317091521e-11` | `4.444444444e-11` | `4.794520548e-11` | 95,936 / 95,936 |
| All fields | `5.0e-11` | `2.041681065e-11` | `4.657534247e-11` | `4.931506849e-11` | 287,808 / 287,808 |

### OptimizedKernel

| Field | Max absolute error | Mean absolute error | P95 absolute error | P99 absolute error | Within `1e-8` |
|---|---:|---:|---:|---:|---:|
| Clean | `625.1427410464` | `0.06020302597` | `7.761612547e-11` | `1.813559909e-5` | 93,191 / 95,936 |
| Dirty | `625.1427410464` | `0.06020302597` | `7.712608012e-11` | `1.813563844e-5` | 93,191 / 95,936 |
| Accrued | `4.983905981e-11` | `1.317091521e-11` | `4.444444444e-11` | `4.794520548e-11` | 95,936 / 95,936 |
| All fields | `625.1427410464` | `0.04013535065` | `4.908738107e-11` | `1.206632268e-6` | 282,322 / 287,808 |

OptimizedKernel's clean/dirty errors exceed tolerance in 2,745 priced valid
cases each. Accrued interest is within tolerance in every priced case. The
error distribution has a long numerical tail: the 95th percentile is within
tolerance, but the 99th percentile is not.

Relative errors are included in [`metrics.json`](metrics.json). Maximum relative
error is 1 for both kernels because some very small expected prices round to
zero at the engine's 10-decimal output scale; for example, `BOND-000269` has
expected clean price `6.641066951765539e-16` and output `0.0000000000`. The
dominant OptimizedKernel failures are instead huge absolute errors on very large
values, despite tiny relative errors.

## Kernel parity

Parity is evaluated only where both kernels returned prices, and additionally
reported with all 96,000 valid inputs in the denominator:

- Compared: 95,936 cases / 287,808 fields.
- Fields within `1e-8`: 282,322 / 287,808 = **98.0939%**.
- Field parity including the 64 valid-input failures: 282,322 / 288,000 =
  **98.0285%**.
- All three fields within tolerance: 93,192 / 96,000 = **97.0750%**.
- Maximum absolute difference: `625.1427410464`.
- Mean absolute difference: `0.04013535063`.
- P95 difference: `0`; P99 difference: `1.2066e-6`.

The 64 implementation rejections are identical for both kernels. Their matching
failure status does not count as numerical parity.

## Worst numerical cases and cause

[`worst_100_cases.csv`](worst_100_cases.csv) contains the 100 priced, valid
cases with the largest absolute field error across either kernel, along with
inputs, each kernel's three outputs, per-field errors, and a diagnostic note.
All 100 are dominated by clean/dirty price errors from OptimizedKernel; accrued
interest remains accurate.

The worst row is `BOND-066654`: 50-year annual bond, yield `-0.499999`, expected
clean/dirty price `235358919324091795.1427410463...`; OptimizedKernel returns
`235358919324091170.0000000000`, an absolute error of `625.1427410464`.
Relative to the expected value this is about `2.66e-15`, but it exceeds the
requested absolute tolerance. At this magnitude, binary64 spacing is 32.0,
which by itself is far larger than `1e-8`.

Across all 2,745 inaccurate OptimizedKernel cases, 2,629 have yields below
`-0.25` and 1,877 have 50-year terms. The 100 worst cases have yields between
`-0.5` and `-0.443633`; 73 use annual coupon frequency, 17 semiannual, and 10
zero-coupon bonds (2-period compounding). The errors occur in clean and dirty
price accumulation when double-precision cash flows, discount base, exponent,
and accrued values are used with `StrictMath.pow` and repeatedly divided
discount factors. At very low yields and long maturities, present values become
large enough for double-precision quantization and accumulation error to violate
an absolute tolerance, although relative error remains small.

## Reproducibility

All files are under this folder. The generator and analyzer use only Python
standard-library modules.

```powershell
python .\data\validation\heavy\generate_heavy_dataset.py
$heavy = (Resolve-Path .\data\validation\heavy).Path
docker run --rm -v "${heavy}:/audit" yubi-bond-engine-audit `
  --bond-engine.input.bonds=/audit/heavy_cases.csv `
  --bond-engine.output.dir=/audit/reference_out `
  --bond-engine.kernel=REFERENCE `
  --bond-engine.elasticity.target-bond-id=BOND-000001
docker run --rm -v "${heavy}:/audit" yubi-bond-engine-audit `
  --bond-engine.input.bonds=/audit/heavy_cases.csv `
  --bond-engine.output.dir=/audit/optimized_out `
  --bond-engine.kernel=OPTIMIZED `
  --bond-engine.elasticity.target-bond-id=BOND-000001
python .\data\validation\heavy\analyze_heavy_results.py
```

The generator seed and classifications are preserved in the generated files.
The input, reference, and classification SHA-256 hashes were identical before
and after a second generator run:

| File | SHA-256 |
|---|---|
| `heavy_cases.csv` | `03563e153085cd6cc711f4244f70b40390e4727122d317f7685cff2ee8962f19` |
| `decimal_reference.csv` | `8242a637567137073b212e0866ad2462509f0af13c5521d677571227b515f217` |
| `case_classification.csv` | `5472ca1ddee0d899ca4234693f9e8fa140aa3adb4e24378707f68396d0124baf` |
| `reference_out/pricing_results.csv` | `e8b22afed63f7fb94a1fcff24c0101b9f679037ced2c488848854f8ca3799062` |
| `optimized_out/pricing_results.csv` | `9c833eec416e7971c2490cd475ef8860361c38a72275bf9c1ffbf32084643ac7` |

Validation ran with Python 3.14.2 and Docker image
`yubi-bond-engine-audit` (`sha256:1bbbc8a1c7293ac0916b4c3404bc57cedcaaaf75a33194eb23e5bb1f52870630`).
The application summaries record 100,000 total rows for each kernel, 95,936
successes, and 4,064 failures. Batch elapsed time was 32,139 ms for Reference
and 16,142 ms for Optimized; these timings are operational observations, not a
controlled benchmark.

## Files

- `generate_heavy_dataset.py` — deterministic 100k case generator and Decimal oracle.
- `heavy_cases.csv` — exact CSV input submitted to the existing engine.
- `decimal_reference.csv` — expected prices and expected rejections.
- `case_classification.csv` — case classes and expected error codes.
- `reference_out/` and `optimized_out/` — full pricing outputs and run summaries.
- `case_results.csv` — every input, both outputs/errors, classification, and per-field errors.
- `valid_input_rejections.csv` — all 64 intended-valid cases rejected by both kernels.
- `worst_100_cases.csv` — ranked largest numerical discrepancies.
- `metrics.json` — machine-readable aggregate and per-field statistics.
- `analyze_heavy_results.py` — reproducible accuracy, parity, coverage, and worst-case analysis.

**Historical baseline conclusion:** Before the approved precision and
30E/360 corrections, OptimizedKernel did not meet the accuracy target and both
kernels rejected 64 valid cases. The post-correction results and remaining 11
risk-measure rejections are documented in the current-status section above.

The reproducible follow-up artifacts are:

- [`remaining_risk_failure_intermediates.csv`](remaining_risk_failure_intermediates.csv) — all 11 remaining failures, full inputs, convention-derived day counts, Decimal prices, duration, and signed DV01.
- [`analyze_remaining_risk_failures.py`](analyze_remaining_risk_failures.py) — standard-library script that regenerates that CSV.
