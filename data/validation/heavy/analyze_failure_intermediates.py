#!/usr/bin/env python3
"""Join exact JVM traces and independent Decimal components for failed cases."""

import csv
import json
from decimal import Decimal
from pathlib import Path

import generate_heavy_dataset as oracle

ROOT = Path(__file__).resolve().parent
INPUT_FIELDS = [
    "bond_id", "currency", "face_value", "coupon_rate", "frequency",
    "issue_date", "first_coupon_date", "maturity_date", "day_count",
    "coupon_policy", "yield_convention", "business_day_convention",
    "calendar_id", "end_of_month", "redemption_per_100", "settlement_date",
    "yield", "market_clean_price",
]
OUTPUT_FIELDS = [
    "clean_price_per_100", "dirty_price_per_100", "accrued_per_100",
]
EXPECTED_FIELDS = {
    "clean_price_per_100": "clean_expected",
    "dirty_price_per_100": "dirty_expected",
    "accrued_per_100": "accrued_expected",
}


def load(path, key):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return {row[key]: row for row in csv.DictReader(stream)}


def independent_components(row):
    maturity = oracle.date.fromisoformat(row["maturity_date"])
    settlement = oracle.date.fromisoformat(row["settlement_date"])
    frequency = int(row["frequency"])
    effective = 2 if frequency == 0 else frequency
    period_months = 12 // effective
    periods = int((maturity.year - oracle.date.fromisoformat(row["issue_date"]).year))
    # Term is the exact number of whole years encoded by the schedule grid.
    while True:
        candidate = periods * effective
        issue = oracle.month_add_from_anchor(
            maturity, candidate * period_months, row["end_of_month"] == "true")
        if issue == oracle.date.fromisoformat(row["issue_date"]):
            total_periods = candidate
            break
        periods -= 1
        if periods < 1:
            raise ValueError(f"Unable to recover schedule term for {row['bond_id']}")

    dates = [
        oracle.month_add_from_anchor(
            maturity, index * period_months, row["end_of_month"] == "true")
        for index in range(total_periods, -1, -1)
    ]
    previous, next_coupon = next(
        (start, end) for start, end in zip(dates, dates[1:])
        if start <= settlement < end
    )
    a_days, e_days, dsc_days = oracle.coupon_period_counts(
        previous, settlement, next_coupon, row["day_count"], effective)
    yield_value = Decimal(row["yield"])
    x = Decimal(1) + yield_value / Decimal(effective)
    w = dsc_days / e_days
    coupon_rate = Decimal(row["coupon_rate"])
    redemption = Decimal(row["redemption_per_100"])
    amounts = []
    start_index = dates.index(next_coupon) - 1
    for index in range(start_index, len(dates) - 1):
        start, end = dates[index], dates[index + 1]
        if frequency == 0:
            amount = Decimal(0)
        elif row["coupon_policy"] == "FIXED_PER_PERIOD":
            amount = Decimal(100) * coupon_rate / Decimal(frequency)
        else:
            amount = Decimal(100) * coupon_rate * oracle.year_fraction(
                start, end, row["day_count"], effective, start, end)
        if end == maturity:
            amount += redemption
        amounts.append(amount)

    if frequency == 0 or a_days == 0:
        accrued = Decimal(0)
    elif row["coupon_policy"] == "FIXED_PER_PERIOD":
        accrued = (
            Decimal(100) * coupon_rate / Decimal(frequency) * a_days / e_days)
    else:
        accrued = Decimal(100) * coupon_rate * oracle.year_fraction(
            previous, settlement, row["day_count"], effective, previous, next_coupon)

    log_x = x.ln()
    fractional_factor = (-w * log_x).exp()
    factor = fractional_factor
    dirty = Decimal(0)
    first_factor = factor
    last_factor = factor
    for amount in amounts:
        last_factor = factor
        dirty += amount * factor
        factor /= x
    return {
        "oracle_previous_coupon": previous.isoformat(),
        "oracle_next_coupon": next_coupon.isoformat(),
        "oracle_a_days": str(a_days),
        "oracle_e_days": str(e_days),
        "oracle_dsc_days": str(dsc_days),
        "oracle_cashflow_count": str(len(amounts)),
        "oracle_first_cashflow": str(amounts[0]) if amounts else "",
        "oracle_last_cashflow": str(amounts[-1]) if amounts else "",
        "oracle_x": str(x),
        "oracle_w": str(w),
        "oracle_log_x": str(log_x),
        "oracle_fractional_discount_factor": str(fractional_factor),
        "oracle_first_discount_factor": str(first_factor),
        "oracle_last_discount_factor": str(last_factor),
        "oracle_clean_expected_recomputed": str(dirty - accrued),
        "oracle_dirty_expected_recomputed": str(dirty),
        "oracle_accrued_expected_recomputed": str(accrued),
    }


def main():
    cases = load(ROOT / "failure_trace_input.csv", "bond_id")
    trace = load(ROOT / "failure_kernel_intermediates.csv", "bond_id")
    expected = load(ROOT / "decimal_reference.csv", "case_id")
    reference = load(ROOT / "reference_out" / "pricing_results.csv", "bond_id")
    optimized = load(ROOT / "optimized_out" / "pricing_results.csv", "bond_id")
    results = load(ROOT / "case_results.csv", "bond_id")
    if not (len(cases) == len(trace) == 2809):
        raise RuntimeError("Expected JVM trace coverage for exactly 2,809 failed valid cases")

    output = []
    for bond_id, input_row in cases.items():
        java = trace[bond_id]
        ref_result = reference[bond_id]
        opt_result = optimized[bond_id]
        oracle_values = expected[bond_id]
        analysis = results[bond_id]
        components = independent_components(input_row)
        errors = {
            field: abs(
                Decimal(opt_result[field]) - Decimal(oracle_values[expected_field]))
            if opt_result["status"] == "SUCCESS" else None
            for field, expected_field in EXPECTED_FIELDS.items()
        }
        max_error = max((value for value in errors.values() if value is not None), default=None)
        max_price = max(
            abs(Decimal(opt_result[field]))
            for field in ("clean_price_per_100", "dirty_price_per_100")
            if opt_result["status"] == "SUCCESS"
        ) if opt_result["status"] == "SUCCESS" else None
        relative_materiality = (
            max_error / max_price if max_error is not None and max_price else None)
        is_rejection = opt_result["status"] != "SUCCESS"
        if is_rejection:
            failure_type = "VALID_INPUT_REJECTION"
            cause = (
                "THIRTY_E_360 period-count construction: E=360/frequency, "
                "A is the 30E/360 PCD-to-settlement count, and DSC=E-A is negative; "
                "CouponPeriodCounts rejects the otherwise validator-accepted regular schedule."
            )
        else:
            failure_type = "OPTIMIZED_NUMERICAL_ACCURACY"
            cause = (
                "OptimizedKernel converts prepared BigDecimal inputs to binary64, "
                "evaluates the fractional discount factor with StrictMath.pow, then "
                "repeatedly divides the double discount factor and accumulates double PVs. "
                "ReferenceKernel and the independent 70-digit Decimal result agree to "
                "the 10-decimal serialization scale."
            )

        row = dict(input_row)
        row.update({
            "failure_type": failure_type,
            "reference_status": ref_result["status"],
            "reference_error_code": ref_result["error_code"],
            "optimized_status": opt_result["status"],
            "optimized_error_code": opt_result["error_code"],
            "optimized_error_message": opt_result["error_message"],
            "reference_clean": ref_result["clean_price_per_100"],
            "reference_dirty": ref_result["dirty_price_per_100"],
            "reference_accrued": ref_result["accrued_per_100"],
            "optimized_clean": opt_result["clean_price_per_100"],
            "optimized_dirty": opt_result["dirty_price_per_100"],
            "optimized_accrued": opt_result["accrued_per_100"],
            "decimal_clean_expected": oracle_values["clean_expected"],
            "decimal_dirty_expected": oracle_values["dirty_expected"],
            "decimal_accrued_expected": oracle_values["accrued_expected"],
            "optimized_clean_absolute_error": (
                str(errors["clean_price_per_100"])
                if errors["clean_price_per_100"] is not None else ""),
            "optimized_dirty_absolute_error": (
                str(errors["dirty_price_per_100"])
                if errors["dirty_price_per_100"] is not None else ""),
            "optimized_accrued_absolute_error": (
                str(errors["accrued_per_100"])
                if errors["accrued_per_100"] is not None else ""),
            "maximum_price_error_relative_to_larger_price": (
                str(relative_materiality) if relative_materiality is not None else ""),
            "reference_decimal_error_max": max(
                Decimal(analysis[f"reference_{field}_absolute_error"])
                for field in OUTPUT_FIELDS
            ) if ref_result["status"] == "SUCCESS" else "",
            "trace_status": java["trace_status"],
            "trace_error": java["trace_error"],
            "support_x": java["support_x"],
            "support_w": java["support_w"],
            "support_accrued": java["support_accrued"],
            "future_cashflow_count": java["future_cashflow_count"],
            "first_cashflow_amount": java["first_cashflow_amount"],
            "last_cashflow_amount": java["last_cashflow_amount"],
            "reference_ln_x": java["reference_ln_x"],
            "reference_exp_argument": java["reference_exp_argument"],
            "reference_fractional_power": java["reference_fractional_power"],
            "reference_first_discount_factor": java["reference_first_discount_factor"],
            "reference_last_discount_factor": java["reference_last_discount_factor"],
            "reference_dirty_unrounded": java["reference_dirty_unrounded"],
            "optimized_x_double": java["optimized_x_double"],
            "optimized_x_hex": java["optimized_x_hex"],
            "optimized_w_double": java["optimized_w_double"],
            "optimized_w_hex": java["optimized_w_hex"],
            "optimized_first_discount_factor": java["optimized_first_discount_factor"],
            "optimized_first_discount_factor_hex": java[
                "optimized_first_discount_factor_hex"],
            "optimized_last_discount_factor": java["optimized_last_discount_factor"],
            "optimized_last_discount_factor_hex": java[
                "optimized_last_discount_factor_hex"],
            "optimized_dirty_double": java["optimized_dirty_double"],
            "optimized_dirty_ulp": java["optimized_dirty_ulp"],
            "optimized_kahan_dirty": java["optimized_kahan_dirty"],
            "optimized_direct_pow_dirty": java["optimized_direct_pow_dirty"],
            "kahan_dirty_error_vs_decimal": (
                str(abs(
                    Decimal(java["optimized_kahan_dirty"])
                    - Decimal(oracle_values["dirty_expected"])))
                if java["trace_status"] == "PRICED" else ""),
            "direct_pow_dirty_error_vs_decimal": (
                str(abs(
                    Decimal(java["optimized_direct_pow_dirty"])
                    - Decimal(oracle_values["dirty_expected"])))
                if java["trace_status"] == "PRICED" else ""),
            "cause": cause,
        })
        row.update(components)
        output.append(row)

    output_path = ROOT / "failure_intermediate_comparison.csv"
    with output_path.open("w", newline="", encoding="utf-8") as stream:
        writer = csv.DictWriter(stream, fieldnames=list(output[0].keys()))
        writer.writeheader()
        writer.writerows(output)

    numerical_rows = [
        row for row in output if row["failure_type"] == "OPTIMIZED_NUMERICAL_ACCURACY"
    ]
    counterfactual_summary = {}
    for metric in (
        "optimized_dirty_absolute_error",
        "kahan_dirty_error_vs_decimal",
        "direct_pow_dirty_error_vs_decimal",
    ):
        errors = sorted(Decimal(row[metric]) for row in numerical_rows)
        counterfactual_summary[metric] = {
            "cases": len(errors),
            "within_1e-8": sum(error <= Decimal("1e-8") for error in errors),
            "max_absolute_error": str(errors[-1]),
            "mean_absolute_error": str(sum(errors) / len(errors)),
            "median_absolute_error": str(errors[len(errors) // 2]),
        }
    summary = {
        "numerical_failure_cases": len(numerical_rows),
        "valid_input_rejections": sum(
            row["failure_type"] == "VALID_INPUT_REJECTION" for row in output),
        "counterfactual_dirty_price_errors": counterfactual_summary,
        "interpretation": (
            "Kahan changes only summation; direct_pow recomputes each discount factor "
            "with StrictMath.pow but retains binary64 inputs and accumulation. Neither "
            "counterfactual changes the production implementation."
        ),
    }
    with (ROOT / "intermediate_diagnostics_summary.json").open(
        "w", encoding="utf-8"
    ) as stream:
        json.dump(summary, stream, indent=2)
        stream.write("\n")

    print(
        f"wrote {len(output)} rows ({sum(row['failure_type'] == 'OPTIMIZED_NUMERICAL_ACCURACY' for row in output)} numerical; "
        f"{sum(row['failure_type'] == 'VALID_INPUT_REJECTION' for row in output)} rejections), "
        f"counterfactual summary {ROOT / 'intermediate_diagnostics_summary.json'}, "
        f"to {output_path}")


if __name__ == "__main__":
    main()
