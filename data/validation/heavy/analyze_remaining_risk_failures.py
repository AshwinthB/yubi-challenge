#!/usr/bin/env python3
"""Reconstruct pre-fix 30E/360 pricing and risk values for regression cases."""

import calendar
import csv
from datetime import date
from decimal import Decimal, localcontext
from pathlib import Path


ROOT = Path(__file__).resolve().parent
INPUT = ROOT / "heavy_cases.csv"
OUTPUT = ROOT / "remaining_risk_failure_intermediates.csv"
ZERO_COUPON_COMPOUNDING_FREQUENCY = 2
FAILURE_CASE_IDS = {
    "BOND-009691",
    "BOND-010409",
    "BOND-016745",
    "BOND-020321",
    "BOND-036379",
    "BOND-036593",
    "BOND-057377",
    "BOND-065156",
    "BOND-079244",
    "BOND-080252",
    "BOND-084281",
}


def add_months(value: date, months: int) -> date:
    month_index = value.month - 1 + months
    year = value.year + month_index // 12
    month = month_index % 12 + 1
    day = min(value.day, calendar.monthrange(year, month)[1])
    return date(year, month, day)


def thirty_e_360_days(start: date, end: date) -> int:
    start_day = min(start.day, 30)
    end_day = min(end.day, 30)
    return (
        (end.year - start.year) * 360
        + (end.month - start.month) * 30
        + end_day
        - start_day
    )


def coupon_dates(row: dict[str, str], effective_frequency: int) -> list[date]:
    issue = date.fromisoformat(row["issue_date"])
    maturity = date.fromisoformat(row["maturity_date"])
    end_of_month = row["end_of_month"].lower() == "true"
    maturity_is_month_end = maturity.day == calendar.monthrange(
        maturity.year, maturity.month
    )[1]
    months_per_period = 12 // effective_frequency
    backwards = []
    period_index = 0

    while True:
        coupon_date = add_months(maturity, -period_index * months_per_period)
        if end_of_month and maturity_is_month_end:
            coupon_date = date(
                coupon_date.year,
                coupon_date.month,
                calendar.monthrange(coupon_date.year, coupon_date.month)[1],
            )
        if coupon_date <= issue:
            if coupon_date != issue:
                raise ValueError(f"{row['bond_id']}: schedule is not regular")
            break
        backwards.append(coupon_date)
        period_index += 1

    return [issue, *reversed(backwards)]


def analyze(row: dict[str, str]) -> dict[str, str]:
    coupon_frequency = int(row["frequency"])
    effective_frequency = (
        coupon_frequency or ZERO_COUPON_COMPOUNDING_FREQUENCY
    )
    dates = coupon_dates(row, effective_frequency)
    settlement = date.fromisoformat(row["settlement_date"])
    period_index = next(
        index
        for index in range(len(dates) - 1)
        if dates[index] <= settlement < dates[index + 1]
    )
    previous_coupon = dates[period_index]
    next_coupon = dates[period_index + 1]
    accrued_days = thirty_e_360_days(previous_coupon, settlement)
    full_period_days = 360 // effective_frequency
    dsc_days = full_period_days - accrued_days
    fractional_exponent = Decimal(dsc_days) / Decimal(full_period_days)
    coupon_rate = Decimal(row["coupon_rate"])
    redemption = Decimal(row["redemption_per_100"])
    yield_value = Decimal(row["yield"])

    with localcontext() as context:
        context.prec = 80
        discount_base = Decimal(1) + yield_value / Decimal(effective_frequency)
        cashflows = []
        for index in range(period_index + 1, len(dates)):
            start = dates[index - 1]
            end = dates[index]
            coupon = Decimal(0)
            if coupon_frequency:
                if row["coupon_policy"] == "FIXED_PER_PERIOD":
                    coupon = Decimal(100) * coupon_rate / Decimal(coupon_frequency)
                else:
                    coupon = (
                        Decimal(100)
                        * coupon_rate
                        * Decimal(thirty_e_360_days(start, end))
                        / Decimal(360)
                    )
            principal = redemption if index == len(dates) - 1 else Decimal(0)
            cashflows.append(coupon + principal)

        dirty_price = Decimal(0)
        duration_numerator = Decimal(0)
        for index, cashflow in enumerate(cashflows):
            time = Decimal(index) + fractional_exponent
            present_value = cashflow * (-time * discount_base.ln()).exp()
            dirty_price += present_value
            duration_numerator += time * present_value

        macaulay_duration = (
            duration_numerator / dirty_price / Decimal(effective_frequency)
        )
        modified_duration = macaulay_duration / discount_base
        signed_dv01 = modified_duration * dirty_price * Decimal("0.0001")

    if dsc_days >= 0 or signed_dv01 >= 0:
        raise ValueError(
            f"{row['bond_id']}: expected negative DSC and signed DV01"
        )

    return {
        "previous_coupon_date": previous_coupon.isoformat(),
        "next_coupon_date": next_coupon.isoformat(),
        "a_days": str(accrued_days),
        "e_days": str(full_period_days),
        "dsc_days": str(dsc_days),
        "fractional_exponent": str(fractional_exponent),
        "first_future_cashflow_per_100": str(cashflows[0]),
        "decimal_dirty_price_per_100": str(dirty_price),
        "modified_duration_years": str(modified_duration),
        "signed_dv01_per_100": str(signed_dv01),
    }


with INPUT.open(encoding="utf-8-sig", newline="") as stream:
    rows = [
        row for row in csv.DictReader(stream)
        if row["bond_id"] in FAILURE_CASE_IDS
    ]

if {row["bond_id"] for row in rows} != FAILURE_CASE_IDS:
    raise ValueError(f"Expected 11 remaining failures, found {len(rows)}")

fieldnames = list(rows[0]) + [
    "previous_coupon_date",
    "next_coupon_date",
    "a_days",
    "e_days",
    "dsc_days",
    "fractional_exponent",
    "first_future_cashflow_per_100",
    "decimal_dirty_price_per_100",
    "modified_duration_years",
    "signed_dv01_per_100",
]

with OUTPUT.open("w", encoding="utf-8", newline="") as stream:
    writer = csv.DictWriter(stream, fieldnames=fieldnames)
    writer.writeheader()
    for row in rows:
        writer.writerow({**row, **analyze(row)})

print(f"Wrote {len(rows)} cases to {OUTPUT}")
