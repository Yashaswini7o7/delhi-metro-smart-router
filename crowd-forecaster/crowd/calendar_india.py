"""Calendar effects used by both the simulator and the model features.

Festival dates are approximate (they follow the lunar calendar and shift every
year). For a real deployment, load them from an official holiday calendar.
"""
from datetime import date

NATIONAL_HOLIDAYS = {(1, 26), (8, 15), (10, 2)}  # Republic Day, Independence Day, Gandhi Jayanti

DIWALI = {
    2024: date(2024, 11, 1),
    2025: date(2025, 10, 20),
    2026: date(2026, 11, 8),
    2027: date(2027, 10, 29),
}

HOLI = {
    2024: date(2024, 3, 25),
    2025: date(2025, 3, 14),
    2026: date(2026, 3, 4),
    2027: date(2027, 3, 22),
}


def is_national_holiday(d: date) -> bool:
    return (d.month, d.day) in NATIONAL_HOLIDAYS


def days_to_diwali(d: date) -> int:
    """Signed days until this year's Diwali (negative = after). Large value if unknown."""
    dw = DIWALI.get(d.year)
    return (dw - d).days if dw else 999


def is_pre_diwali_shopping(d: date) -> bool:
    """The ~10 days before Diwali, when markets get very busy."""
    return 0 < days_to_diwali(d) <= 10


def is_holi(d: date) -> bool:
    return HOLI.get(d.year) == d


def is_monsoon(d: date) -> bool:
    return d.month in (7, 8, 9)
