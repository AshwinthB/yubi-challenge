import csv
from decimal import Decimal, getcontext
from math import ceil
from pathlib import Path

getcontext().prec = 70
ROOT = Path(__file__).resolve().parent
FIELDS = {
    "clean_price_per_100": "clean",
    "dirty_price_per_100": "dirty",
    "accrued_per_100": "accrued",
}


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return {row["bond_id"]: row for row in csv.DictReader(stream)}


def percentile(values, fraction):
    return sorted(values)[ceil(fraction * len(values)) - 1]


def error_metrics(actual_rows, expected_rows):
    errors = []
    relative_errors = []
    successful = 0
    for bond_id, actual in actual_rows.items():
        if actual["status"] != "SUCCESS":
            continue
        successful += 1
        expected = expected_rows[bond_id]
        for actual_field, expected_field in FIELDS.items():
            difference = abs(
                Decimal(actual[actual_field]) - Decimal(expected[expected_field]))
            expected_value = abs(Decimal(expected[expected_field]))
            errors.append(difference)
            relative_errors.append(
                difference / expected_value
                if expected_value
                else (Decimal(0) if difference == 0 else Decimal("Infinity")))

    return successful, errors, relative_errors


def print_metrics(name, actual_rows, expected_rows):
    successful, errors, relative_errors = error_metrics(actual_rows, expected_rows)
    if not errors:
        raise ValueError(f"{name} produced no successful prices")
    total_cases = len(expected_rows)
    count_1e8 = sum(error <= Decimal("1e-8") for error in errors)
    count_1e10 = sum(error <= Decimal("1e-10") for error in errors)
    print(
        f"{name}: accepted={successful}/{total_cases} "
        f"failed={total_cases - successful} fields={len(errors)}")
    print(
        f"  absolute max={max(errors)} mean={sum(errors) / len(errors)} "
        f"p95={percentile(errors, .95)} p99={percentile(errors, .99)}")
    print(
        f"  relative max={max(relative_errors)} "
        f"mean={sum(relative_errors) / len(relative_errors)} "
        f"p95={percentile(relative_errors, .95)} "
        f"p99={percentile(relative_errors, .99)}")
    print(
        f"  within_1e-8={count_1e8}/{len(errors)} "
        f"({count_1e8 / len(errors) * 100:.6f}%) "
        f"within_1e-10={count_1e10}/{len(errors)} "
        f"({count_1e10 / len(errors) * 100:.6f}%)")


def main():
    expected = read_csv(ROOT / "accuracy_5000_reference.csv")
    reference = read_csv(ROOT / "accuracy_reference_kernel_output.csv")
    optimized = read_csv(ROOT / "accuracy_optimized_kernel_output.csv")
    print_metrics("ReferenceKernel", reference, expected)
    print_metrics("OptimizedKernel", optimized, expected)

    parity = []
    parity_cases = 0
    for bond_id, reference_row in reference.items():
        optimized_row = optimized[bond_id]
        if reference_row["status"] != "SUCCESS" or optimized_row["status"] != "SUCCESS":
            continue
        parity_cases += 1
        for field in FIELDS:
            parity.append(abs(
                Decimal(reference_row[field]) - Decimal(optimized_row[field])))
    within_1e8 = sum(error <= Decimal("1e-8") for error in parity)
    print(
        f"Kernel parity: accepted={parity_cases}/{len(expected)} fields={len(parity)} "
        f"within_1e-8={within_1e8}/{len(parity)} "
        f"({within_1e8 / len(parity) * 100:.6f}%) max={max(parity)} "
        f"p95={percentile(parity, .95)} p99={percentile(parity, .99)}")


if __name__ == "__main__":
    main()
