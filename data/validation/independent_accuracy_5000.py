import calendar
import csv
import random
from datetime import date
from decimal import Decimal, getcontext
from pathlib import Path

getcontext().prec = 70
random.seed(20261205)

ROOT = Path(__file__).resolve().parent
INPUT = ROOT / "accuracy_5000.csv"
REFERENCE = ROOT / "accuracy_5000_reference.csv"
BASES = [
    "THIRTY_360_US",
    "ACT_ACT_ICMA",
    "ACT_360",
    "ACT_365F",
    "THIRTY_E_360",
    "ACT_ACT_ISDA",
]
FREQUENCIES = [0, 1, 2, 4]
RATES = [
    Decimal("0"), Decimal("0.0001"), Decimal("0.001"), Decimal("0.01"),
    Decimal("0.05"), Decimal("0.15"), Decimal("0.50"), Decimal("1.0"),
]
YIELDS = [
    Decimal("-0.5"), Decimal("-0.4999"), Decimal("-0.25"), Decimal("-0.05"),
    Decimal("-0.001"), Decimal("-0.00001"), Decimal("-0.0000000001"),
    Decimal("0"), Decimal("0.0000000001"), Decimal("0.00001"),
    Decimal("0.001"), Decimal("0.05"), Decimal("0.25"), Decimal("0.9999"),
    Decimal("1.0"),
]

def month_add(d, offset, eom):
    month_index = d.year * 12 + d.month - 1 + offset
    year, month = divmod(month_index, 12)
    month += 1
    last = calendar.monthrange(year, month)[1]
    month_end = d.day == calendar.monthrange(d.year, d.month)[1]
    return date(year, month, last if eom and month_end else min(d.day, last))

def scheduled_date(maturity, periods_back, months_per_period, eom):
    return month_add(maturity, -periods_back * months_per_period, eom)

def actual_30_360_us(start, end):
    d1, d2 = start.day, end.day
    start_last_feb = start.month == 2 and d1 == calendar.monthrange(start.year, 2)[1]
    end_last_feb = end.month == 2 and d2 == calendar.monthrange(end.year, 2)[1]
    if start_last_feb:
        d1 = 30
        if end_last_feb:
            d2 = 30
    if d1 == 31:
        d1 = 30
    if d2 == 31 and d1 >= 30:
        d2 = 30
    return 360 * (end.year - start.year) + 30 * (end.month - start.month) + d2 - d1

def actual_30e_360(start, end):
    d1 = 30 if start.day == 31 else start.day
    d2 = 30 if end.day == 31 else end.day
    return 360 * (end.year - start.year) + 30 * (end.month - start.month) + d2 - d1

def price_reference(row, years):
    maturity = date.fromisoformat(row["maturity_date"])
    issue = date.fromisoformat(row["issue_date"])
    settlement = date.fromisoformat(row["settlement_date"])
    frequency = int(row["frequency"])
    effective = 2 if frequency == 0 else frequency
    period_months = 12 // effective
    eom = row["end_of_month"] == "true"
    period_count = years * effective
    dates = [scheduled_date(maturity, i, period_months, eom)
             for i in range(period_count, -1, -1)]
    pcd, ncd = next((a, b) for a, b in zip(dates, dates[1:])
                    if a <= settlement < b)
    actual_a = (settlement - pcd).days
    actual_dsc = (ncd - settlement).days
    basis = row["day_count"]
    if basis in ("THIRTY_360_US", "THIRTY_E_360"):
        a = Decimal(actual_30_360_us(pcd, settlement) if basis == "THIRTY_360_US"
                    else actual_30e_360(pcd, settlement))
        e = Decimal(360) / Decimal(effective)
        dsc = e - a
    elif basis == "ACT_360":
        a, e, dsc = Decimal(actual_a), Decimal(360) / Decimal(effective), Decimal(actual_dsc)
    elif basis == "ACT_365F":
        a, e, dsc = Decimal(actual_a), Decimal(365) / Decimal(effective), Decimal(actual_dsc)
    else:
        a, e, dsc = Decimal(actual_a), Decimal((ncd - pcd).days), Decimal(actual_dsc)
    coupon_rate = Decimal(row["coupon_rate"])
    coupon = Decimal(0) if frequency == 0 else Decimal(100) * coupon_rate / Decimal(effective)
    accrued = Decimal(0) if frequency == 0 else coupon * a / e
    y = Decimal(row["yield"])
    x = Decimal(1) + y / Decimal(effective)
    w = dsc / e
    dirty = Decimal(0)
    future_dates = [d for d in dates[1:] if d > settlement]
    for k, payment_date in enumerate(future_dates):
        cashflow = coupon + (Decimal(100) if payment_date == maturity else Decimal(0))
        dirty += cashflow / (x ** (Decimal(k) + w))
    return dirty - accrued, dirty, accrued

def choose_yield(index):
    if index % 20 == 0:
        return YIELDS[(index // 20) % len(YIELDS)]
    return Decimal(random.randint(-500000, 1000000)) / Decimal(1000000)

headers = [
    "bond_id", "currency", "face_value", "coupon_rate", "frequency",
    "issue_date", "first_coupon_date", "maturity_date", "day_count",
    "coupon_policy", "yield_convention", "business_day_convention",
    "calendar_id", "end_of_month", "redemption_per_100", "settlement_date",
    "yield", "market_clean_price",
]
with open(INPUT, "w", newline="", encoding="utf-8") as fi, \
        open(REFERENCE, "w", newline="", encoding="utf-8") as fr:
    wi, wr = csv.DictWriter(fi, fieldnames=headers), csv.writer(fr)
    wi.writeheader()
    wr.writerow(["bond_id", "clean", "dirty", "accrued"])
    for i in range(5000):
        frequency = FREQUENCIES[i % len(FREQUENCIES)]
        effective = 2 if frequency == 0 else frequency
        leap_day_case = i % 50 == 0
        years = 4 if leap_day_case else [1, 2, 5, 10, 30, 50][(i // 4) % 6]
        if leap_day_case:
            maturity = date(2044, 2, 29)
        else:
            year = 2030 + (i % 20)
            month = (i % 12) + 1
            last_day = calendar.monthrange(year, month)[1]
            day_options = [15, last_day, min(28, last_day), random.randint(1, last_day)]
            maturity = date(year, month, day_options[(i // 12) % len(day_options)])
        eom = leap_day_case or i % 3 != 0
        period_months = 12 // effective
        period_count = years * effective
        issue = scheduled_date(maturity, period_count, period_months, eom)
        first = scheduled_date(maturity, period_count - 1, period_months, eom)
        dates = [scheduled_date(maturity, j, period_months, eom)
                 for j in range(period_count, -1, -1)]
        if leap_day_case:
            settlement = issue
        elif i % 4 == 0:
            settlement = dates[random.randrange(len(dates) - 1)]
        elif i % 4 == 1:
            settlement = dates[-2].fromordinal(dates[-2].toordinal() - 1)
            if settlement < issue:
                settlement = issue
        else:
            settlement = date.fromordinal(
                issue.toordinal() + random.randint(1, (maturity - issue).days - 1))
        rate = Decimal(0) if frequency == 0 else (
            RATES[(i // 4) % len(RATES)] if i % 2 == 0
            else Decimal(random.randint(0, 10000)) / Decimal(10000)
        )
        y = choose_yield(i)
        basis = BASES[(i // 3) % len(BASES)]
        bond_id = f"ACC-{i + 1:04d}"
        row = {
            "bond_id": bond_id, "currency": "USD", "face_value": "100000",
            "coupon_rate": str(rate), "frequency": str(frequency),
            "issue_date": str(issue), "first_coupon_date": "" if frequency == 0 else str(first),
            "maturity_date": str(maturity), "day_count": basis,
            "coupon_policy": "FIXED_PER_PERIOD",
            "yield_convention": "PERIODIC_COUPON_YIELD_STREET",
            "business_day_convention": "UNADJUSTED", "calendar_id": "USD",
            "end_of_month": str(eom).lower(), "redemption_per_100": "100",
            "settlement_date": str(settlement), "yield": str(y),
            "market_clean_price": "",
        }
        wi.writerow(row)
        clean, dirty, accrued = price_reference(row, years)
        wr.writerow([bond_id, str(clean), str(dirty), str(accrued)])
print(f"wrote {INPUT} and {REFERENCE}; seed=20261205; cases=5000")
