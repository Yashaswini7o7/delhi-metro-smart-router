"""
Synthetic hourly ridership generator.

WHY SYNTHETIC? Station-hour ridership for Delhi Metro isn't publicly available
at this granularity. Instead of using random noise, we simulate data with
realistic, documented STRUCTURE, so the forecasting problem is non-trivial:

  footfall(station, hour) =
        station_base                     (category x random station size x interchange boost)
      x hourly_profile[category][hour]   (office: two sharp peaks, market: evening, ...)
      x day_of_week_effect[category]     (offices quiet on Sunday, markets busy)
      x calendar effects                 (national holidays, Holi, pre-Diwali shopping, monsoon rain days)
      x long-term growth trend           (+6% / year)
      x special events                   (random stadium event evenings - NOT predictable by the model)
      x noise                            (multiplicative log-normal)

Being honest about this in the README matters: the ML pipeline is real, the
data is simulated. Swapping in real data later only means replacing this file.
"""
from __future__ import annotations

from datetime import date, datetime, timedelta

import numpy as np
import pandas as pd

from . import calendar_india as cal

OPERATING_HOURS = list(range(5, 24))  # first trains ~5:30, last ~23:30

CATEGORY_BASE = {
    "OFFICE": 2400, "TRANSPORT_HUB": 2800, "MARKET": 1700,
    "RESIDENTIAL": 1100, "EDUCATION": 1400, "AIRPORT": 700,
}

# (peak hour, width, height) Gaussian bumps per category; summed into a 24h profile
PROFILE_BUMPS = {
    "RESIDENTIAL": [(8.5, 1.2, 1.0), (18.5, 1.6, 0.75), (13, 4.0, 0.25)],
    "OFFICE": [(9.3, 0.9, 1.0), (18.3, 1.1, 0.95), (13.5, 1.5, 0.25)],
    "MARKET": [(12, 3.0, 0.45), (18.5, 2.0, 1.0)],
    "EDUCATION": [(8.5, 1.0, 1.0), (15.5, 1.5, 0.7)],
    "AIRPORT": [(6, 1.5, 0.8), (13, 5.0, 0.6), (20.5, 2.0, 0.9)],
    "TRANSPORT_HUB": [(9, 1.5, 0.9), (13, 4.0, 0.6), (18.5, 2.0, 1.0)],
}

# Mon..Sun multipliers
DOW_EFFECT = {
    "OFFICE": [1.0, 1.02, 1.02, 1.0, 0.97, 0.45, 0.28],
    "MARKET": [0.85, 0.75, 0.85, 0.85, 0.95, 1.2, 1.3],   # many Delhi markets close one weekday
    "EDUCATION": [1.0, 1.0, 1.0, 1.0, 0.95, 0.4, 0.25],
    "AIRPORT": [1.0, 0.95, 0.95, 1.0, 1.08, 1.05, 1.1],
    "TRANSPORT_HUB": [1.0, 0.95, 0.95, 0.97, 1.05, 1.0, 1.05],
    "RESIDENTIAL": [1.0, 1.0, 1.0, 1.0, 0.98, 0.75, 0.6],
}

EVENT_STATION = "JLN_STADIUM"


def hourly_profile(category: str) -> np.ndarray:
    hours = np.arange(24)
    prof = np.zeros(24)
    for peak, width, height in PROFILE_BUMPS[category]:
        prof += height * np.exp(-0.5 * ((hours - peak) / width) ** 2)
    return prof / prof.max()


def simulate(stations: pd.DataFrame, start: date, end: date, seed: int = 7) -> pd.DataFrame:
    """Hourly footfall (entries + exits) for every station, start..end inclusive."""
    rng = np.random.default_rng(seed)
    days = pd.date_range(start, end, freq="D")
    hours = np.array(OPERATING_HOURS)

    profiles = {c: hourly_profile(c) for c in PROFILE_BUMPS}
    station_scale = rng.lognormal(0.0, 0.35, size=len(stations))
    n_lines = stations["lines"].str.count(r"\|") + 1

    # Day-level effects shared by all stations (one draw per day)
    rain_day = np.array([cal.is_monsoon(d.date()) and rng.random() < 0.3 for d in days])
    event_day = rng.random(len(days)) < 1 / 25

    frames = []
    for i, st in enumerate(stations.itertuples(index=False)):
        cat = st.category
        base = CATEGORY_BASE[cat] * station_scale[i] * (1.0 + 0.35 * (n_lines.iloc[i] - 1))
        prof = profiles[cat][hours]

        day_mult = np.empty(len(days))
        for j, ts in enumerate(days):
            d = ts.date()
            m = DOW_EFFECT[cat][d.weekday()]
            if cal.is_national_holiday(d):
                m *= 0.45
            if cal.is_holi(d):
                m *= 0.25
            if cal.is_pre_diwali_shopping(d):
                m *= 1.5 if cat == "MARKET" else (1.25 if cat == "TRANSPORT_HUB" else 1.0)
            if cal.days_to_diwali(d) == 0:
                m *= 0.5
            if rain_day[j]:
                m *= 0.88
            if cat == "EDUCATION" and (d.month == 6 or (d.month == 5 and d.day > 15) or (d.month == 7 and d.day < 15)):
                m *= 0.5  # summer vacation
            years = (d - start).days / 365.25
            m *= 1.06 ** years
            day_mult[j] = m

        grid = base * np.outer(day_mult, prof)  # days x hours

        if st.id == EVENT_STATION:
            ev_hours = (hours >= 17) & (hours <= 22)
            grid[np.ix_(event_day, ev_hours)] *= 3.0

        noise = rng.lognormal(0.0, 0.08, size=grid.shape)
        footfall = rng.poisson(np.maximum(grid * noise, 0.0))

        ts = (days.values[:, None] + (hours * np.timedelta64(1, "h"))[None, :]).ravel()
        frames.append(pd.DataFrame({
            "timestamp": ts,
            "station_id": st.id,
            "footfall": footfall.ravel().astype(np.int32),
        }))

    df = pd.concat(frames, ignore_index=True)
    df["station_id"] = df["station_id"].astype("category")
    return df.sort_values(["station_id", "timestamp"], kind="stable").reset_index(drop=True)


def default_window(today: date | None = None, days: int = 540) -> tuple[date, date]:
    """Simulate up to yesterday so the service has fresh history for 'next 7 days' forecasts."""
    today = today or datetime.now().date()
    end = today - timedelta(days=1)
    return end - timedelta(days=days - 1), end
