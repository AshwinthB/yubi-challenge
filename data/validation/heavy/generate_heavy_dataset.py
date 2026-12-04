#!/usr/bin/env python3
"""Generate a deterministic heavy bond-pricing dataset and a 70-digit oracle."""

import argparse
import calendar
import csv
import random
from datetime import date, timedelta
from decimal import Decimal, getcontext
from pathlib import Path

getcontext().prec = 70
SEED = 20261205
ROOT = Path(__file__).resolve().parent
DAY_COUNTS = [
    "THIRTY_360_US",
    "ACT_ACT_ICMA",
    "ACT_360",
    "ACT_365F",
    "THIRTY_E_360",
    "ACT_ACT_ISDA",
]
FREQUENCIES = [0, 1, 2, 4]
TERMS = [1, 2, 5, 10, 30, 50]
YIELDS = [
    Decimal("-0.5"),
    Decimal("-0.499999"),
    Decimal("-0.499"),
    Decimal("-0.25"),
    Decimal("-0.0000000001"),
    Decimal("0"),
    Decimal("0.0000000001"),
    Decimal("0.0001"),
    Decimal("0.05"),
    Decimal("0.25"),
    Decimal("0.999"),
    Decimal("0.999999"),
    Decimal("1"),
]
COUPONS = [
    Decimal("0"),
    Decimal("0.000001"),
    Decimal("0.0001"),
    Decimal("0.01"),
    Decimal("0.05"),
    Decimal("0.15"),
    Decimal("0.5"),
    Decimal("0.9999"),
    Decimal("1"),
]
HEADERS = [
    "bond_id",
    "currency",
    "face_value",
    "coupon_rate",
    "frequency",
    "issue_date",
    "first_coupon_date",
    "maturity_date",
    "day_count",
    "coupon_policy",
    "yield_convention",
    "business_day_convention",
    "calendar_id",
    "end_of_month",
    "redemption_per_100",
    "settlement_date",
    "yield",
    "market_clean_price",
]


def month_add_from_anchor(anchor, months_back, end_of_month):
    month_index = anchor.year * 12 + anchor.month - 1 - months_back
    year, month_zero = divmod(month_index, 12)
    month = month_zero + 1
    last_day = calendar.monthrange(year, month)[1]
    anchor_is_month_end = anchor.day == calendar.monthrange(anchor.year, anchor.month)[1]
    day = last_day if end_of_month and anchor_is_month_end else min(anchor.day, last_day)
    return date(year, month, day)


def actual_30_360_us(start, end):
    day1, day2 = start.day, end.day
    start_is_feb_end = start.month == 2 and start.day == calendar.monthrange(start.year, 2)[1]
    end_is_feb_end = end.month == 2 and end.day == calendar.monthrange(end.year, 2)[1]
    if start_is_feb_end:
        day1 = 30
        if end_is_feb_end:
            day2 = 30
    if day1 == 31:
        day1 = 30
    if day2 == 31 and day1 >= 30:
        day2 = 30
    return 360 * (end.year - start.year) + 30 * (end.month - start.month) + day2 - day1


def actual_30e_360(start, end):
    day1 = 30 if start.day == 31 else start.day
    day2 = 30 if end.day == 31 else end.day
    return 360 * (end.year - start.year) + 30 * (end.month - start.month) + day2 - day1


def year_fraction(start, end, basis, frequency, period_start, period_end):
    actual_days = Decimal((end - start).days)
    if basis == "THIRTY_360_US":
        return Decimal(actual_30_360_us(start, end)) / Decimal(360)
    if basis == "THIRTY_E_360":
        return Decimal(actual_30e_360(start, end)) / Decimal(360)
    if basis == "ACT_360":
        return actual_days / Decimal(360)
    if basis == "ACT_365F":
        return actual_days / Decimal(365)
    if basis == "ACT_ACT_ICMA":
        period_days = Decimal((period_end - period_start).days)
        return actual_days / (Decimal(frequency) * period_days)
    if basis == "ACT_ACT_ISDA":
        total = Decimal(0)
        cursor = start
        while cursor < end:
            boundary = date(cursor.year + 1, 1, 1)
            piece_end = min(boundary, end)
            denominator = Decimal(366 if calendar.isleap(cursor.year) else 365)
            total += Decimal((piece_end - cursor).days) / denominator
            cursor = piece_end
        return total
    raise ValueError(f"Unknown independent day count: {basis}")


def coupon_period_counts(start, settlement, end, basis, frequency):
    actual_a = (settlement - start).days
    actual_dsc = (end - settlement).days
    if basis == "THIRTY_360_US":
        a = Decimal(actual_30_360_us(start, settlement))
        e = Decimal(360 // frequency)
        dsc = e - a
    elif basis == "THIRTY_E_360":
        a = Decimal(actual_30e_360(start, settlement))
        e = Decimal(360 // frequency)
        dsc = e - a
    elif basis == "ACT_360":
        a, e, dsc = Decimal(actual_a), Decimal(360 // frequency), Decimal(actual_dsc)
    elif basis == "ACT_365F":
        a = Decimal(actual_a)
        e = Decimal(365) / Decimal(frequency)
        dsc = Decimal(actual_dsc)
    else:
        a = Decimal(actual_a)
        e = Decimal((end - start).days)
        dsc = Decimal(actual_dsc)
    return a, e, dsc


def price_decimal(row):
    maturity = date.fromisoformat(row["maturity_date"])
    issue = date.fromisoformat(row["issue_date"])
    settlement = date.fromisoformat(row["settlement_date"])
    frequency = int(row["frequency"])
    effective_frequency = 2 if frequency == 0 else frequency
    months_per_period = 12 // effective_frequency
    term_years = int(row["term_years"])
    total_periods = term_years * effective_frequency
    eom = row["end_of_month"] == "true"
    dates = [
        month_add_from_anchor(
            maturity,
            periods_back * months_per_period,
            eom,
        )
        for periods_back in range(total_periods, -1, -1)
    ]
    containing = next(
        (start, end)
        for start, end in zip(dates, dates[1:])
        if start <= settlement < end
    )
    previous_coupon, next_coupon = containing
    a_days, e_days, dsc_days = coupon_period_counts(
        previous_coupon,
        settlement,
        next_coupon,
        row["day_count"],
        effective_frequency,
    )
    coupon_rate = Decimal(row["coupon_rate"])
    redemption = Decimal(row["redemption_per_100"])
    policy = row["coupon_policy"]

    def period_coupon(period_start, period_end):
        if frequency == 0:
            return Decimal(0)
        if policy == "FIXED_PER_PERIOD":
            return Decimal(100) * coupon_rate / Decimal(frequency)
        return Decimal(100) * coupon_rate * year_fraction(
            period_start,
            period_end,
            row["day_count"],
            effective_frequency,
            period_start,
            period_end,
        )

    next_coupon_index = dates.index(next_coupon) - 1
    future_values = []
    for period_index in range(next_coupon_index, len(dates) - 1):
        period_start, payment_date = dates[period_index], dates[period_index + 1]
        if payment_date <= settlement:
            continue
        amount = period_coupon(period_start, payment_date)
        if payment_date == maturity:
            amount += redemption
        future_values.append(amount)

    accrued = Decimal(0)
    if frequency != 0 and a_days != 0:
        if policy == "FIXED_PER_PERIOD":
            coupon = Decimal(100) * coupon_rate / Decimal(frequency)
            accrued = coupon * a_days / e_days
        else:
            accrued = Decimal(100) * coupon_rate * year_fraction(
                previous_coupon,
                settlement,
                row["day_count"],
                effective_frequency,
                previous_coupon,
                next_coupon,
            )

    yield_value = Decimal(row["yield"])
    discount_base = Decimal(1) + yield_value / Decimal(effective_frequency)
    if discount_base <= 0:
        raise ValueError("Generator produced a non-positive discount base")
    fractional_exponent = dsc_days / e_days
    log_base = discount_base.ln()
    discount_factor = (-fractional_exponent * log_base).exp()
    dirty = Decimal(0)
    for amount in future_values:
        dirty += amount * discount_factor
        discount_factor /= discount_base
    clean = dirty - accrued
    return clean, dirty, accrued


def random_maturity(rng, index):
    year = rng.randint(2030, 2069)
    month = rng.randint(1, 12)
    last = calendar.monthrange(year, month)[1]
    day = rng.choice([1, 15, 28, min(29, last), min(30, last), last])
    return date(year, month, day)


def random_settlement(rng, schedule_dates):
    period_index = rng.randrange(len(schedule_dates) - 1)
    start, end = schedule_dates[period_index], schedule_dates[period_index + 1]
    mode = rng.randrange(5)
    if mode == 0:
        return start
    if mode == 1 and (end - start).days > 1:
        return start + timedelta(days=1)
    if mode == 2 and (end - start).days > 1:
        return end - timedelta(days=1)
    offset = rng.randrange((end - start).days)
    return start + timedelta(days=offset)


def make_case(rng, index, category):
    bond_id = f"BOND-{index + 1:06d}"
    frequency = FREQUENCIES[index % len(FREQUENCIES)]
    effective_frequency = 2 if frequency == 0 else frequency
    day_count = DAY_COUNTS[(index // 4) % len(DAY_COUNTS)]
    term_years = TERMS[(index // 24) % len(TERMS)]
    maturity = random_maturity(rng, index)
    eom = rng.random() < 0.5
    months_per_period = 12 // effective_frequency
    periods = term_years * effective_frequency
    dates = [
        month_add_from_anchor(maturity, back * months_per_period, eom)
        for back in range(periods, -1, -1)
    ]
    issue = dates[0]
    first_coupon = dates[1] if frequency != 0 else None
    settlement = random_settlement(rng, dates)
    coupon_rate = Decimal(0) if frequency == 0 else (
        rng.choice(COUPONS) if rng.random() < 0.35
        else Decimal(rng.randrange(0, 1000001)) / Decimal(1000000)
    )
    yield_value = rng.choice(YIELDS) if rng.random() < 0.5 else (
        Decimal(rng.randrange(-500000, 1000001)) / Decimal(1000000)
    )
    coupon_policy = rng.choice(["FIXED_PER_PERIOD", "ACCRUAL_BASED"])
    face_value = rng.choice(["100", "1000", "100000", "1000000000"])
    redemption = rng.choice(["80", "95", "100", "120", "200"])

    row = {
        "bond_id": bond_id,
        "currency": "USD",
        "face_value": face_value,
        "coupon_rate": str(coupon_rate),
        "frequency": str(frequency),
        "issue_date": issue.isoformat(),
        "first_coupon_date": "" if first_coupon is None else first_coupon.isoformat(),
        "maturity_date": maturity.isoformat(),
        "day_count": day_count,
        "coupon_policy": coupon_policy,
        "yield_convention": "PERIODIC_COUPON_YIELD_STREET",
        "business_day_convention": "UNADJUSTED",
        "calendar_id": "USD",
        "end_of_month": str(eom).lower(),
        "redemption_per_100": redemption,
        "settlement_date": settlement.isoformat(),
        "yield": str(yield_value),
        "market_clean_price": "",
        "case_id": bond_id,
        "classification": category,
        "expected_error_code": "",
        "term_years": str(term_years),
    }

    if category == "INVALID":
        invalid_kind = index % 4
        if invalid_kind == 0:
            row["coupon_rate"] = "1.01"
            row["expected_error_code"] = "INVALID_COUPON_RATE"
        elif invalid_kind == 1:
            row["frequency"] = "3"
            row["first_coupon_date"] = ""
            row["expected_error_code"] = "INVALID_FREQUENCY"
        elif invalid_kind == 2:
            row["yield"] = "1.0001"
            row["expected_error_code"] = "YIELD_OUT_OF_RANGE"
        else:
            row["currency"] = "ZZZ"
            row["expected_error_code"] = "INVALID_CURRENCY"
    elif category == "UNSUPPORTED":
        unsupported_issue = issue + timedelta(days=1)
        row["issue_date"] = unsupported_issue.isoformat()
        if settlement < unsupported_issue:
            row["settlement_date"] = unsupported_issue.isoformat()
        row["expected_error_code"] = "UNSUPPORTED_STUB"

    return row, dates


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--count", type=int, default=100_000)
    args = parser.parse_args()
    if args.count < 100:
        raise SystemExit("--count must be at least 100")

    rng = random.Random(SEED)
    valid_count = args.count * 96 // 100
    unsupported_count = args.count * 2 // 100
    invalid_count = args.count - valid_count - unsupported_count
    categories = (
        ["VALID_SUPPORTED"] * valid_count
        + ["UNSUPPORTED"] * unsupported_count
        + ["INVALID"] * invalid_count
    )
    rng.shuffle(categories)

    input_path = ROOT / "heavy_cases.csv"
    reference_path = ROOT / "decimal_reference.csv"
    metadata_path = ROOT / "case_classification.csv"
    input_fields = HEADERS
    metadata_fields = [
        "case_id",
        "classification",
        "expected_error_code",
        "term_years",
        "coupon_policy",
        "face_value",
        "redemption_per_100",
    ]
    with (
        input_path.open("w", newline="", encoding="utf-8") as input_file,
        reference_path.open("w", newline="", encoding="utf-8") as reference_file,
        metadata_path.open("w", newline="", encoding="utf-8") as metadata_file,
    ):
        input_writer = csv.DictWriter(input_file, fieldnames=input_fields)
        reference_writer = csv.writer(reference_file)
        metadata_writer = csv.DictWriter(metadata_file, fieldnames=metadata_fields)
        input_writer.writeheader()
        reference_writer.writerow([
            "case_id", "classification", "clean_expected", "dirty_expected",
            "accrued_expected", "reference_status", "expected_error_code",
        ])
        metadata_writer.writeheader()

        for index, category in enumerate(categories):
            row, _ = make_case(rng, index, category)
            input_writer.writerow({field: row[field] for field in input_fields})
            metadata_writer.writerow({field: row[field] for field in metadata_fields})
            if category == "VALID_SUPPORTED":
                clean, dirty, accrued = price_decimal(row)
                reference_writer.writerow([
                    row["bond_id"], category, str(clean), str(dirty), str(accrued),
                    "EXPECTED_SUCCESS", "",
                ])
            else:
                reference_writer.writerow([
                    row["bond_id"], category, "", "", "", "EXPECTED_REJECTION",
                    row["expected_error_code"],
                ])

    print(
        f"seed={SEED} cases={args.count} valid_supported={valid_count} "
        f"unsupported={unsupported_count} invalid={invalid_count}")
    print(f"input={input_path}")
    print(f"reference={reference_path}")
    print(f"classification={metadata_path}")


if __name__ == "__main__":
    main()
