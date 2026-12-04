#!/usr/bin/env python3
"""Compare both production-kernel outputs with the independent Decimal oracle."""

import csv
import json
import math
from collections import Counter
from decimal import Decimal
from pathlib import Path

ROOT = Path(__file__).resolve().parent
FIELDS = {
    "clean_price_per_100": "clean_expected",
    "dirty_price_per_100": "dirty_expected",
    "accrued_per_100": "accrued_expected",
}
TOLERANCE = Decimal("1e-8")


def load_rows(path, key):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return {row[key]: row for row in csv.DictReader(stream)}


def percentile(values, percentile_value):
    return sorted(values)[math.ceil(percentile_value * len(values)) - 1]


def decimal_metric(values, mode):
    if not values:
        return None
    if mode == "max":
        value = max(values)
    elif mode == "mean":
        value = sum(values) / len(values)
    elif mode == "p95":
        value = percentile(values, 0.95)
    elif mode == "p99":
        value = percentile(values, 0.99)
    else:
        raise ValueError(f"Unknown metric: {mode}")
    return str(value)


def classify_actual(row, category, expected_error):
    if category == "VALID_SUPPORTED":
        if row["status"] == "SUCCESS":
            return "VALID_SUPPORTED_ACCEPTED"
        return "VALID_INPUT_IMPLEMENTATION_REJECTION"
    if category == "UNSUPPORTED":
        return (
            "UNSUPPORTED_CORRECTLY_REJECTED"
            if row["status"] == "FAILED" and row["error_code"] == expected_error
            else "UNSUPPORTED_CLASSIFICATION_MISMATCH"
        )
    return (
        "INVALID_CORRECTLY_REJECTED"
        if row["status"] == "FAILED" and row["error_code"] == expected_error
        else "INVALID_CLASSIFICATION_MISMATCH"
    )


def diagnostics(input_row, max_error):
    if max_error is None:
        return "No numerical output; inspect error_code and error_message."
    try:
        price_scale = max(
            abs(Decimal(input_row["clean_price_per_100"]))
            if input_row.get("clean_price_per_100")
            else Decimal(0),
            Decimal(1),
        )
    except Exception:
        price_scale = Decimal(1)
    if max_error > Decimal("1e-8"):
        return (
            "OptimizedKernel double conversion, fractional StrictMath.pow, and "
            "repeated double discount-factor division/summation; absolute error "
            "is amplified on large present values and long negative-yield cash-flow tails."
        )
    return (
        "Observed difference is within 1e-8; remaining error is consistent with "
        "10-decimal result serialization and finite-precision arithmetic."
    )


def kernel_metrics(kernel_rows, expected_rows, metadata_rows):
    supported = [
        bond_id for bond_id, meta in metadata_rows.items()
        if meta["classification"] == "VALID_SUPPORTED"
    ]
    successes = []
    accepted_errors = {field: [] for field in FIELDS}
    accepted_relative_errors = {field: [] for field in FIELDS}
    accurate_fields = 0
    accurate_cases = 0
    failure_codes = Counter()
    errors_by_case = {}
    for bond_id in supported:
        result = kernel_rows[bond_id]
        if result["status"] != "SUCCESS":
            failure_codes[result["error_code"]] += 1
            errors_by_case[bond_id] = None
            continue
        successes.append(bond_id)
        expected = expected_rows[bond_id]
        case_errors = {}
        case_accurate = True
        for actual_field, expected_field in FIELDS.items():
            difference = abs(
                Decimal(result[actual_field]) - Decimal(expected[expected_field]))
            expected_value = abs(Decimal(expected[expected_field]))
            accepted_errors[actual_field].append(difference)
            accepted_relative_errors[actual_field].append(
                difference / expected_value if expected_value else (
                    Decimal(0) if difference == 0 else Decimal("Infinity")))
            case_errors[actual_field] = difference
            if difference <= TOLERANCE:
                accurate_fields += 1
            else:
                case_accurate = False
        if case_accurate:
            accurate_cases += 1
        errors_by_case[bond_id] = case_errors

    all_accepted_errors = [
        error for field_errors in accepted_errors.values() for error in field_errors
    ]
    field_total = len(supported) * len(FIELDS)
    within_field_total = accurate_fields
    field_stats = {}
    for field, errors in accepted_errors.items():
        relative_errors = accepted_relative_errors[field]
        field_stats[field] = {
            "fields_priced": len(errors),
            "within_1e-8": sum(error <= TOLERANCE for error in errors),
            "max_absolute_error": decimal_metric(errors, "max"),
            "mean_absolute_error": decimal_metric(errors, "mean"),
            "p95_absolute_error": decimal_metric(errors, "p95"),
            "p99_absolute_error": decimal_metric(errors, "p99"),
            "max_relative_error": decimal_metric(relative_errors, "max"),
            "mean_relative_error": decimal_metric(relative_errors, "mean"),
            "p95_relative_error": decimal_metric(relative_errors, "p95"),
            "p99_relative_error": decimal_metric(relative_errors, "p99"),
        }
    return {
        "supported_cases": len(supported),
        "accepted_cases": len(successes),
        "failed_valid_cases": len(supported) - len(successes),
        "failure_codes": dict(failure_codes),
        "accepted_field_count": len(all_accepted_errors),
        "field_denominator_including_failures": field_total,
        "accepted_field_accuracy": (
            within_field_total / len(all_accepted_errors) if all_accepted_errors else 0
        ),
        "field_accuracy_including_failures": (
            within_field_total / field_total if field_total else 0
        ),
        "case_accuracy_including_failures": accurate_cases / len(supported),
        "accurate_cases": accurate_cases,
        "all_accepted_fields_within_1e-8": (
            len(all_accepted_errors) > 0
            and within_field_total == len(all_accepted_errors)
        ),
        "all_valid_cases_accurate": accurate_cases == len(supported),
        "overall_absolute_error": {
            "max": decimal_metric(all_accepted_errors, "max"),
            "mean": decimal_metric(all_accepted_errors, "mean"),
            "p95": decimal_metric(all_accepted_errors, "p95"),
            "p99": decimal_metric(all_accepted_errors, "p99"),
        },
        "overall_relative_error": {
            "max": decimal_metric([
                error for errors in accepted_relative_errors.values() for error in errors
            ], "max"),
            "mean": decimal_metric([
                error for errors in accepted_relative_errors.values() for error in errors
            ], "mean"),
            "p95": decimal_metric([
                error for errors in accepted_relative_errors.values() for error in errors
            ], "p95"),
            "p99": decimal_metric([
                error for errors in accepted_relative_errors.values() for error in errors
            ], "p99"),
        },
        "per_field": field_stats,
        "errors_by_case": errors_by_case,
    }


def main():
    inputs = load_rows(ROOT / "heavy_cases.csv", "bond_id")
    expected = load_rows(ROOT / "decimal_reference.csv", "case_id")
    metadata = load_rows(ROOT / "case_classification.csv", "case_id")
    reference = load_rows(ROOT / "reference_out" / "pricing_results.csv", "bond_id")
    optimized = load_rows(ROOT / "optimized_out" / "pricing_results.csv", "bond_id")

    if not (
        len(inputs) == len(expected) == len(metadata)
        == len(reference) == len(optimized) == 100_000
    ):
        raise RuntimeError("The case/reference/kernel-output sets must each contain 100,000 rows")

    ref_stats = kernel_metrics(reference, expected, metadata)
    opt_stats = kernel_metrics(optimized, expected, metadata)

    category_counts = Counter(row["classification"] for row in metadata.values())
    actual_counts = {
        "reference": Counter(row["status"] for row in reference.values()),
        "optimized": Counter(row["status"] for row in optimized.values()),
    }
    expected_rejection_mismatches = []
    implementation_rejections = Counter()
    actual_categories = Counter()
    case_output_rows = []
    for bond_id, input_row in inputs.items():
        meta = metadata[bond_id]
        ref_row, opt_row = reference[bond_id], optimized[bond_id]
        ref_class = classify_actual(ref_row, meta["classification"], meta["expected_error_code"])
        opt_class = classify_actual(opt_row, meta["classification"], meta["expected_error_code"])
        actual_categories[(ref_class, opt_class)] += 1
        if ref_class == "VALID_INPUT_IMPLEMENTATION_REJECTION":
            implementation_rejections[ref_row["error_code"]] += 1
        if ref_class.endswith("MISMATCH") or opt_class.endswith("MISMATCH"):
            expected_rejection_mismatches.append(bond_id)

        out = dict(input_row)
        out.update({
            "classification": meta["classification"],
            "expected_error_code": meta["expected_error_code"],
            "reference_classification": ref_class,
            "reference_status": ref_row["status"],
            "reference_error_code": ref_row["error_code"],
            "reference_error_message": ref_row["error_message"],
            "optimized_classification": opt_class,
            "optimized_status": opt_row["status"],
            "optimized_error_code": opt_row["error_code"],
            "optimized_error_message": opt_row["error_message"],
        })
        if meta["classification"] == "VALID_SUPPORTED":
            oracle = expected[bond_id]
            for name, result in (("reference", ref_row), ("optimized", opt_row)):
                for actual_field, expected_field in FIELDS.items():
                    error_key = f"{name}_{actual_field}_absolute_error"
                    out[error_key] = (
                        str(abs(Decimal(result[actual_field]) - Decimal(oracle[expected_field])))
                        if result["status"] == "SUCCESS" else ""
                    )
        case_output_rows.append(out)

    output_fields = list(case_output_rows[0].keys())
    with (ROOT / "case_results.csv").open("w", newline="", encoding="utf-8") as stream:
        writer = csv.DictWriter(stream, fieldnames=output_fields)
        writer.writeheader()
        writer.writerows(case_output_rows)

    parity_errors = {field: [] for field in FIELDS}
    parity_cases = 0
    parity_accurate_cases = 0
    for bond_id, meta in metadata.items():
        if meta["classification"] != "VALID_SUPPORTED":
            continue
        if reference[bond_id]["status"] != "SUCCESS" or optimized[bond_id]["status"] != "SUCCESS":
            continue
        parity_cases += 1
        case_accurate = True
        for field in FIELDS:
            difference = abs(
                Decimal(reference[bond_id][field]) - Decimal(optimized[bond_id][field]))
            parity_errors[field].append(difference)
            if difference > TOLERANCE:
                case_accurate = False
        if case_accurate:
            parity_accurate_cases += 1
    parity_all = [value for values in parity_errors.values() for value in values]
    parity_accurate = sum(value <= TOLERANCE for value in parity_all)
    parity_stats = {
        "jointly_priced_valid_cases": parity_cases,
        "compared_fields": len(parity_all),
        "within_1e-8": parity_accurate,
        "within_1e-8_percent_of_compared_fields": (
            parity_accurate / len(parity_all) if parity_all else 0
        ),
        "field_denominator_including_valid_input_failures": (
            category_counts["VALID_SUPPORTED"] * len(FIELDS)
        ),
        "within_1e-8_percent_including_valid_input_failures": (
            parity_accurate / (category_counts["VALID_SUPPORTED"] * len(FIELDS))
            if category_counts["VALID_SUPPORTED"] else 0
        ),
        "cases_with_all_fields_within_1e-8": parity_accurate_cases,
        "case_parity_percent_including_valid_input_failures": (
            parity_accurate_cases / category_counts["VALID_SUPPORTED"]
            if category_counts["VALID_SUPPORTED"] else 0
        ),
        "max_absolute_difference": str(max(parity_all)) if parity_all else None,
        "mean_absolute_difference": str(sum(parity_all) / len(parity_all))
        if parity_all else None,
        "p95_absolute_difference": str(percentile(parity_all, 0.95))
        if parity_all else None,
        "p99_absolute_difference": str(percentile(parity_all, 0.99))
        if parity_all else None,
        "per_field": {
            field: {
                "max": str(max(values)) if values else None,
                "mean": str(sum(values) / len(values)) if values else None,
                "p95": str(percentile(values, 0.95)) if values else None,
                "p99": str(percentile(values, 0.99)) if values else None,
                "within_1e-8": sum(value <= TOLERANCE for value in values),
            }
            for field, values in parity_errors.items()
        },
    }

    worst_rows = []
    for bond_id, meta in metadata.items():
        if meta["classification"] != "VALID_SUPPORTED":
            continue
        ref_row, opt_row = reference[bond_id], optimized[bond_id]
        if ref_row["status"] != "SUCCESS" or opt_row["status"] != "SUCCESS":
            continue
        oracle = expected[bond_id]
        error_values = {}
        for kernel_name, result in (("reference", ref_row), ("optimized", opt_row)):
            for actual_field, expected_field in FIELDS.items():
                error_values[f"{kernel_name}_{actual_field}_error"] = abs(
                    Decimal(result[actual_field]) - Decimal(oracle[expected_field]))
        worst_field, worst_error = max(error_values.items(), key=lambda item: item[1])
        row = dict(inputs[bond_id])
        row.update({
            "classification": "VALID_SUPPORTED",
            "reference_clean": ref_row["clean_price_per_100"],
            "reference_dirty": ref_row["dirty_price_per_100"],
            "reference_accrued": ref_row["accrued_per_100"],
            "optimized_clean": opt_row["clean_price_per_100"],
            "optimized_dirty": opt_row["dirty_price_per_100"],
            "optimized_accrued": opt_row["accrued_per_100"],
            "worst_field_and_kernel": worst_field,
            "worst_absolute_error": str(worst_error),
            "diagnostic": diagnostics(inputs[bond_id], worst_error),
        })
        row.update({name: str(error) for name, error in error_values.items()})
        worst_rows.append((worst_error, row))
    worst_rows.sort(key=lambda pair: pair[0], reverse=True)
    worst_fields = list(worst_rows[0][1].keys()) if worst_rows else []
    with (ROOT / "worst_100_cases.csv").open(
        "w", newline="", encoding="utf-8"
    ) as stream:
        writer = csv.DictWriter(stream, fieldnames=worst_fields)
        writer.writeheader()
        writer.writerows(row for _, row in worst_rows[:100])

    rejection_rows = []
    for bond_id, input_row in inputs.items():
        if metadata[bond_id]["classification"] != "VALID_SUPPORTED":
            continue
        ref_row, opt_row = reference[bond_id], optimized[bond_id]
        if ref_row["status"] == "SUCCESS" and opt_row["status"] == "SUCCESS":
            continue
        rejection_rows.append({
            **input_row,
            "classification": "VALID_INPUT_IMPLEMENTATION_REJECTION",
            "reference_error_code": ref_row["error_code"],
            "reference_error_message": ref_row["error_message"],
            "optimized_error_code": opt_row["error_code"],
            "optimized_error_message": opt_row["error_message"],
        })
    if rejection_rows:
        with (ROOT / "valid_input_rejections.csv").open(
            "w", newline="", encoding="utf-8"
        ) as stream:
            writer = csv.DictWriter(stream, fieldnames=list(rejection_rows[0].keys()))
            writer.writeheader()
            writer.writerows(rejection_rows)

    supported_rows = [
        inputs[bond_id] for bond_id, meta in metadata.items()
        if meta["classification"] == "VALID_SUPPORTED"
    ]
    day_count_counts = Counter(row["day_count"] for row in supported_rows)
    frequency_counts = Counter(row["frequency"] for row in supported_rows)
    policy_counts = Counter(row["coupon_policy"] for row in supported_rows)
    yields = [Decimal(row["yield"]) for row in supported_rows]
    month_end_maturities = sum(
        int(row["maturity_date"][8:10])
        == __import__("calendar").monthrange(
            int(row["maturity_date"][:4]), int(row["maturity_date"][5:7]))[1]
        for row in supported_rows
    )
    leap_day_settlements = sum(
        row["settlement_date"].endswith("-02-29") for row in supported_rows
    )

    result = {
        "dataset": {
            "seed": 20261205,
            "total_cases": len(inputs),
            "categories": dict(category_counts),
            "reference_output_status": dict(actual_counts["reference"]),
            "optimized_output_status": dict(actual_counts["optimized"]),
            "actual_classification_pairs": {
                f"{ref}|{opt}": count for (ref, opt), count in actual_categories.items()
            },
            "implementation_rejections_among_valid": dict(implementation_rejections),
            "invalid_or_unsupported_classification_mismatches": len(
                expected_rejection_mismatches
            ),
            "mismatch_case_ids": expected_rejection_mismatches[:100],
            "coverage": {
                "valid_day_counts": dict(day_count_counts),
                "valid_frequencies": dict(frequency_counts),
                "valid_coupon_policies": dict(policy_counts),
                "negative_yields": sum(value < 0 for value in yields),
                "zero_yields": sum(value == 0 for value in yields),
                "positive_yields": sum(value > 0 for value in yields),
                "min_yield": str(min(yields)),
                "max_yield": str(max(yields)),
                "month_end_maturities": month_end_maturities,
                "leap_day_settlements": leap_day_settlements,
                "maturities_1_2_5_10_30_50_years": dict(
                    Counter(metadata[bond_id]["term_years"] for bond_id in metadata
                            if metadata[bond_id]["classification"] == "VALID_SUPPORTED")
                ),
            },
        },
        "tolerance_absolute": str(TOLERANCE),
        "valid_input_coverage": {
            "intended_valid_supported_cases": category_counts["VALID_SUPPORTED"],
            "reference_accepted": ref_stats["accepted_cases"],
            "reference_percent": ref_stats["accepted_cases"] / category_counts["VALID_SUPPORTED"],
            "optimized_accepted": opt_stats["accepted_cases"],
            "optimized_percent": opt_stats["accepted_cases"] / category_counts["VALID_SUPPORTED"],
            "both_accepted": sum(
                metadata[bond_id]["classification"] == "VALID_SUPPORTED"
                and reference[bond_id]["status"] == "SUCCESS"
                and optimized[bond_id]["status"] == "SUCCESS"
                for bond_id in inputs
            ),
        },
        "ReferenceKernel": {k: v for k, v in ref_stats.items() if k != "errors_by_case"},
        "OptimizedKernel": {k: v for k, v in opt_stats.items() if k != "errors_by_case"},
        "kernel_parity": parity_stats,
        "invalid_case_outcomes": {
            "count": category_counts["INVALID"],
            "correctly_rejected_by_both": sum(
                metadata[bond_id]["classification"] == "INVALID"
                and classify_actual(
                    reference[bond_id], "INVALID", metadata[bond_id]["expected_error_code"]
                ) == "INVALID_CORRECTLY_REJECTED"
                and classify_actual(
                    optimized[bond_id], "INVALID", metadata[bond_id]["expected_error_code"]
                ) == "INVALID_CORRECTLY_REJECTED"
                for bond_id in inputs
            ),
        },
        "unsupported_case_outcomes": {
            "count": category_counts["UNSUPPORTED"],
            "correctly_rejected_by_both": sum(
                metadata[bond_id]["classification"] == "UNSUPPORTED"
                and classify_actual(
                    reference[bond_id], "UNSUPPORTED", metadata[bond_id]["expected_error_code"]
                ) == "UNSUPPORTED_CORRECTLY_REJECTED"
                and classify_actual(
                    optimized[bond_id], "UNSUPPORTED", metadata[bond_id]["expected_error_code"]
                ) == "UNSUPPORTED_CORRECTLY_REJECTED"
                for bond_id in inputs
            ),
        },
    }
    with (ROOT / "metrics.json").open("w", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
        stream.write("\n")

    print(json.dumps({
        "cases": result["dataset"],
        "coverage": result["valid_input_coverage"],
        "ReferenceKernel": result["ReferenceKernel"],
        "OptimizedKernel": result["OptimizedKernel"],
        "kernel_parity": result["kernel_parity"],
        "invalid_case_outcomes": result["invalid_case_outcomes"],
        "unsupported_case_outcomes": result["unsupported_case_outcomes"],
    }, indent=2))


if __name__ == "__main__":
    main()
