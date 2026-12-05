# Final Audit Test Report

## Latest test execution

The Maven suite was rerun for the final audit in the Maven 3.9.9 / Eclipse Temurin 21 Docker image:

```text
docker run --rm -v "${PWD}:/workspace" -w /workspace maven:3.9.9-eclipse-temurin-21 mvn -B clean test
```

Actual Maven result:

```text
[INFO] Tests run: 159, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Surefire XML reports under `target/surefire-reports` were used to derive the category counts. `Failed` combines test failures and errors. The prior version of this report recorded 149 tests; the latest run supersedes that count. `GoldenPricingTest` is separated from integration tests, and API and batch packages are listed separately.

| Test folder/category | Run | Passed | Failed | Skipped |
|---|---:|---:|---:|---:|
| unit | 109 | 109 | 0 | 0 |
| integration (excluding golden) | 9 | 9 | 0 | 0 |
| golden | 12 | 12 | 0 | 0 |
| invariants | 2 | 2 | 0 | 0 |
| adversarial | 10 | 10 | 0 | 0 |
| parity | 1 | 1 | 0 | 0 |
| performance | 1 | 1 | 0 | 0 |
| api | 11 | 11 | 0 | 0 |
| batch | 1 | 1 | 0 | 0 |
| **Total** | **159** | **159** | **0** | **0** |

The previous baseline had 12 skipped golden cases. With the completed fixture installed, all 12 ran and passed; the total skipped count is now zero.

## Other final-audit validation

The package goal also completed successfully and reran all 159 Maven tests:

```text
docker run --rm -v "${PWD}:/workspace" -w /workspace maven:3.9.9-eclipse-temurin-21 mvn -B clean package
```

Frontend commands and results:

```text
cd frontend
npm ci
npm test
npm run build
```

Vitest passed 25 tests across 4 files. `npm run build` also succeeded; Vite reported an advisory that the main minified JavaScript chunk exceeds 500 kB.

## Existing-test audit before additions

| Requirement | Audit status | Existing passing coverage |
|---|---|---|
| Accounting identity and output rounding | PARTIAL | `PricingKernelTest.bothKernelsPreserveDirtyEqualsCleanPlusAccrued`; `PricingKernelTest.cleanPriceUsesUnroundedDirtyAndAccruedValues` covers the independent output rounding fixture, not 2,000 generated bonds. |
| Yield monotonicity | PARTIAL | `PricingKernelTest.referencePriceStrictlyDecreasesAcrossFiftyIncreasingYields` covers 50 reference-kernel yields for one bond. |
| Yield-solver round trips | PARTIAL | `Prompt6AnalyticsVerificationTest.solvesOneThousandRandomYieldRoundTrips` covers 1,000 seeded bonds. |
| Parallel determinism | PASSING | `ParallelBatchDeterminismTest.sequentialAndParallelRunsAreNumericallyAndByteIdentical` covers 10,000 rows for both kernels and workers 1, 2, 4 and 8. |
| Cash-flow structure | PARTIAL | `CashFlowAndAccruedInterestTest.generatesTenCouponsOfFourAndRedeemsPrincipalOnceAtMaturity`; `CouponScheduleGeneratorTest.buildsTenChronologicalSemiannualPeriodsFromMaturity`. |
| Fixed-per-period coupons | PARTIAL | `CashFlowAndAccruedInterestTest.generatesTenCouponsOfFourAndRedeemsPrincipalOnceAtMaturity` checks a fixed schedule example, not every generated coupon across random bonds. |
| Accrued-interest formula, non-negativity and coupon-date zero | PARTIAL | `CashFlowAndAccruedInterestTest.accruedInterestIsTwoOnJuneFifteenthForIcmaAndUsThirty360`; `CashFlowAndAccruedInterestTest.couponDateHasZeroAccruedInterestAndSevenStrictlyFutureFlows`. |
| Risk finite differences | PASSING | `Prompt6AnalyticsVerificationTest.verifiesRiskAgainstFiniteDifferencesForFiveHundredRandomBonds` covers 500 seeded cases. |
| Zero-coupon duration | PARTIAL | `RiskAnalyticsTest.zeroCouponMacaulayDurationIsExactlyFiveYears` covers a single five-year case. |
| Stub rejection with API status/code | PASSING | `FinancialApiTest.unsupportedStubReturnsFourTwentyTwo` asserts HTTP 422 and `UNSUPPORTED_STUB`. |
| Unknown day-count string | PARTIAL | `BondCsvParserTest.recordsInvalidEnumInput` covers `INVALID_ENUM`; no distinct `UNSUPPORTED_CONVENTION` code exists. |
| Month-end maturity and 30/360 day counts | PARTIAL | `CouponScheduleGeneratorTest.rollsEveryDateToMonthEndWhenMaturityIsMonthEnd`; `DayCountConventionTest.thirty360UsAdjustsBothThirtyFirstDates`; `DayCountConventionTest.thirty360UsAppliesTheFebruaryEndRule`; `DayCountConventionTest.thirtyE360DoesNotApplyTheFebruaryRule`. These do not combine all requested dates at pricing level. |
| Yield boundaries | PARTIAL | `PricingRequestValidatorTest.acceptsBothInclusiveYieldBoundaries` checks validation, while pricing-result status/error coverage was incomplete. |
| Market quote statuses | PARTIAL | `MarketDataTest.assessesEveryQuoteStatusAndAcceptsTheExactAgeBoundary`; `MarketDataTest.unusableQuoteStatusesFailInsteadOfFallingBack` checks selected error codes but not all financial result statuses. |
| CSV quoted fields and missing headers | PARTIAL | `CsvReaderTest.readsQuotedCommasEscapedQuotesAndEmptyFields`; `CsvReaderTest.acceptsCrLfAndReportsMissingRequiredHeaders` do not exercise priced bond IDs or batch exit status. |
| Empty/header-only batch, duplicate IDs, one-payment, 50-year, and 100,000-row cases | MISSING | No sufficient existing test covered these exact cases. |

The existing Prompt 6 finite-difference and Prompt 10 parallel determinism tests were retained and reused; they were not duplicated or rewritten.

## New invariant coverage

`Prompt11InvariantTest.seededRandomBondsPreservePricingCashFlowAndAccrualInvariants` evaluates exactly 2,000 reproducible valid bonds with `java.util.Random(20261204)`. It covers the six supported day-count bases, supported coupon frequencies, EOM/non-EOM schedules, non-negative yields, and coupon-date as well as intra-period settlements.

- Exact accounting identity is checked before rounding. Dirty raw value is recomputed from prepared cash flows; clean raw is dirty raw minus accrued raw.
- Each published dirty, accrued and clean value is checked independently at scale 10 with `HALF_EVEN`. No exact additivity assertion is made for rounded outputs.
- Accrued interest is checked against the supported fixed-coupon A/E calculation, is non-negative, and is zero on coupon dates. No universal one-coupon upper bound is imposed.
- Non-negative-coupon prices strictly decrease when yield increases by `0.0001`.
- Yield-solver recovery is less than `1e-9`; measured maximum difference was `1.750885e-11`.
- Cash-flow count and chronology, principal exactly once on the final maturity flow, no flows after maturity, and every fixed coupon amount are checked.
- 118 of the 2,000 samples were zero-coupon bonds. Their Macaulay duration was checked against remaining coupon-period time divided by effective frequency, within `1e-32` for DECIMAL128 arithmetic.

The invariant run printed:

```text
Prompt 11 invariants: cases=2000 seed=20261204 zeroCouponCases=118 maxYieldDifference=1.75088500000e-11 failures=0
```

## Adversarial results

All supported adversarial tests passed with explicit statuses and error codes for failed financial requests:

| Case | Result |
|---|---|
| Leap-day settlement and one day before/on/after coupon date | `SUCCESS`; accrued is zero on the coupon date and non-negative on adjacent dates. |
| EOM maturity on February 28 and February 29 | Both schedules end on maturity; both price as `SUCCESS`. |
| 30/360 US vs 30E/360, settlement July 31 | US `A=150, E=180`, accrued `3.3333333333`; 30E `A=152, E=180`, accrued `3.3777777778`; resulting clean prices differ. |
| One payment remaining, settlement one day before maturity | `SUCCESS`; hand formula `dirtyRaw = 104 / (1 + 0.08/2)^(1/181)`, `accruedRaw = 4*180/181`, and `cleanRaw = dirtyRaw - accruedRaw` matched independently rounded outputs. |
| 50-year bond | `SUCCESS`. |
| Yields `-0.5`, `-0.4999`, `0.9999`, `1.0` | `SUCCESS`. |
| Yield `1.0001` | `FAILED`, `YIELD_OUT_OF_RANGE`. |
| Coupon rates 0 and 1.0 at frequency 2 | Both `SUCCESS`. |
| Stub request | Existing `FinancialApiTest.unsupportedStubReturnsFourTwentyTwo`: HTTP 422, `UNSUPPORTED_STUB`. |
| Unknown day-count CSV value | Batch pricing row `FAILED`, `INVALID_ENUM` (the current supported error). |
| Quoted-comma bond ID | `"BOND,COMMA"` parsed and priced as `SUCCESS`. |
| Missing, stale, duplicate market quotes | `FAILED` with `NO_PRICING_INPUT`, `STALE`, and `DUPLICATE`, respectively. |
| Header-deficient bonds CSV | `BatchExecutionTest.bondFileMissingRequiredHeaderUsesFatalExitCodeTwo`: CSV format error and exit code 2. |
| Duplicate bond IDs with different settlements | Both input rows were priced as `SUCCESS`. |
| 100,000-record parallel production batch | 100,000 input and output rows; 95,000 succeeded and 5,000 generated invalid coupon rates failed as expected; 8 workers. |

The scale test printed:

```text
Prompt 11 parallel scale: input=100000 output=100000 succeeded=95000 failed=5000 workers=8
```

## Reused verification statistics

- **Prompt 10 determinism:** `ParallelBatchDeterminismTest` passed for 10,000 records per kernel, including sequential repeats and parallel worker counts 1, 2, 4 and 8. Numeric results and serialized CSV bytes matched the sequential baseline.
- **Prompt 6 yield round trips:** 1,000 cases, seed `20261204`, maximum absolute yield difference `2.95602431422e-12`, failures 0.
- **Prompt 6 finite-difference risk:** 500 cases, seed `20261204`, maximum modified-duration relative difference `1.08849360739e-08`, maximum convexity relative difference `6.02995590012e-07`, failures 0.
- **Kernel parity:** 5,000 cases, seed `20261204`, maximum absolute difference `1.00001784631e-10`, maximum relative difference `1.75559380946e-12`, failures 0.
- **Golden pricing:** total 12, populated 12, passed 12, failed 0, skipped 0. Both production kernels' actual values matched the completed expected values at scale 10; the fixture tolerance remains `1e-06`.

## Completed golden cases

The fixture at `data/golden/pricing_golden_cases.csv` was replaced byte-for-byte from `C:\Users\ashwi\Downloads\pricing_golden_cases_completed.csv`. The prior fixture is preserved as `data/golden/pricing_golden_cases.csv.before_completed_values_20261204.bak`. All 12 case IDs are unique, all three expected fields are populated, and every tolerance is `1e-06`.

The expected values and actual outputs are listed in clean / accrued / dirty order. The Reference and Optimized columns are actual outputs from the respective production kernels; both matched each expected tuple exactly at the published scale.

| Case | Expected clean / accrued / dirty | Reference actual clean / accrued / dirty | Optimized actual clean / accrued / dirty | Result |
|---|---|---|---|---|
| G01 | 100.0000000000 / 0.0000000000 / 100.0000000000 | 100.0000000000 / 0.0000000000 / 100.0000000000 | 100.0000000000 / 0.0000000000 / 100.0000000000 | PASS |
| G02 | 103.2315573523 / 2.0000000000 / 105.2315573523 | 103.2315573523 / 2.0000000000 / 105.2315573523 | 103.2315573523 / 2.0000000000 / 105.2315573523 | PASS |
| G03 | 96.8539112706 / 2.0000000000 / 98.8539112706 | 96.8539112706 / 2.0000000000 / 98.8539112706 | 96.8539112706 / 2.0000000000 / 98.8539112706 | PASS |
| G04 | 96.8539112706 / 2.0000000000 / 98.8539112706 | 96.8539112706 / 2.0000000000 / 98.8539112706 | 96.8539112706 / 2.0000000000 / 98.8539112706 | PASS |
| G05 | 101.5032287718 / 2.0444444444 / 103.5476732162 | 101.5032287718 / 2.0444444444 / 103.5476732162 | 101.5032287718 / 2.0444444444 / 103.5476732162 | PASS |
| G06 | 101.5579281110 / 2.0164383562 / 103.5743664672 | 101.5579281110 / 2.0164383562 / 103.5743664672 | 101.5579281110 / 2.0164383562 / 103.5743664672 | PASS |
| G07 | 100.6635257688 / 0.0000000000 / 100.6635257688 | 100.6635257688 / 0.0000000000 / 100.6635257688 | 100.6635257688 / 0.0000000000 / 100.6635257688 | PASS |
| G08 | 97.4712341585 / 4.8821917808 / 102.3534259393 | 97.4712341585 / 4.8821917808 / 102.3534259393 | 97.4712341585 / 4.8821917808 / 102.3534259393 | PASS |
| G09 | 92.8457044922 / 0.0000000000 / 92.8457044922 | 92.8457044922 / 0.0000000000 / 92.8457044922 | 92.8457044922 / 0.0000000000 / 92.8457044922 | PASS |
| G10 | 72.1218198874 / 0.0000000000 / 72.1218198874 | 72.1218198874 / 0.0000000000 / 72.1218198874 | 72.1218198874 / 0.0000000000 / 72.1218198874 | PASS |
| G11 | 95.7982412508 / 3.8500000000 / 99.6482412508 | 95.7982412508 / 3.8500000000 / 99.6482412508 | 95.7982412508 / 3.8500000000 / 99.6482412508 | PASS |
| G12 | 127.5885437773 / 3.0000000000 / 130.5885437773 | 127.5885437773 / 3.0000000000 / 130.5885437773 | 127.5885437773 / 3.0000000000 / 130.5885437773 | PASS |

### Focused and full test commands

- Focused command: `mvn -B -Dtest=GoldenPricingTest test`. Actual result: 12 run, 0 failures, 0 errors, 0 skipped; golden summary `total=12 populated=12 passed=12 failed=0 skipped=0`; `BUILD SUCCESS`.
- Historical prior execution: `mvn -B clean test` reported 149 run, 0 failures, 0 errors, and 0 skipped in 2:17. The latest final-audit run above reported 159 passing tests and supersedes that total.
- One initial full-suite attempt omitted the agent and ended with 13 Mockito self-attach errors in API and batch tests. With the agent supplied through the test environment, the retry passed. No source, test, or pricing logic was changed to address this container limitation.

### Audit evidence

The supplied [golden_calculation_audit.md](file:///C:/Users/ashwi/Downloads/golden_calculation_audit.md) documents Method A (Python `Decimal`, 60 digits), Method B (separate `mpmath`/`dateutil` implementation), and LibreOffice 24.2.7.2 as a secondary cross-check. It states there are no unresolved cases and describes the project's `PERIODIC_COUPON_YIELD_STREET` convention and independent scale-10 `HALF_EVEN` rounding. These are findings documented by the supplied audit; the independent calculations were not reproduced in this task.

## Blocked and not attempted

No production features, API fields, error codes, batch semantics or summary fields were added. The following requested outcomes are **BLOCKED BY CURRENT IMPLEMENTATION** and were not fabricated as tests:

| Requested behavior | Why blocked |
|---|---|
| `UNSUPPORTED_EX_COUPON` | Ex-coupon is listed as unsupported; no ex-coupon request field or corresponding error code exists. |
| `UNSUPPORTED_CONVENTION` as a distinct error code | Unknown day-count strings currently follow the enum parsing path and return `INVALID_ENUM`; that actual behavior is tested instead. |
| Header-only batch succeeds with exit code 0 and zero records | Batch execution requires an elasticity target bond; an empty input cannot provide it and follows the fatal path. |
| Duplicate-ID flag in `run_summary.json` | The summary schema has no duplicate-ID field. Duplicate rows are independently priced, but the summary flag was not tested or added. |

No golden cases are skipped. The audit's documented limitation remains that LibreOffice's `PRICE` uses simple interest when one coupon period remains; none of G01–G12 has that case, and the engine's periodic-yield formula remains unchanged.
