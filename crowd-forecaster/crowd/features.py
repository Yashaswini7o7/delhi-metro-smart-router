"""
Feature engineering for station-hour footfall forecasting.

THE LEAKAGE RULE (most important idea in this file):
We forecast up to 7 days (168 hours) ahead. At prediction time we only know
data up to "now", so every lag feature must be at least 168 hours old.
lag_24 (yesterday) would look great in a backtest and be unusable in production
for anything past tomorrow - that's target leakage.
"""
from __future__ import annotations

import warnings

import numpy as np
import pandas as pd

from . import calendar_india as cal

HORIZON_HOURS = 168
WEEK = 168
LAGS = [WEEK, 2 * WEEK, 3 * WEEK, 4 * WEEK]

FEATURES = [
    "station_code", "category_code", "n_lines", "hour", "dow", "is_weekend", "month",
    "is_holiday", "is_holi", "pre_diwali", "is_monsoon",
    "lag_168", "lag_336", "same_hour_mean_4w", "same_hour_std_4w",
]
CATEGORICAL = ["station_code", "category_code"]


def calendar_features(ts: pd.Series) -> pd.DataFrame:
    dates = ts.dt.date
    unique_dates = pd.Series(pd.unique(dates))
    lookup = pd.DataFrame({
        "d": unique_dates,
        "is_holiday": unique_dates.map(cal.is_national_holiday).astype(np.int8),
        "is_holi": unique_dates.map(cal.is_holi).astype(np.int8),
        "pre_diwali": unique_dates.map(cal.is_pre_diwali_shopping).astype(np.int8),
        "is_monsoon": unique_dates.map(cal.is_monsoon).astype(np.int8),
    }).set_index("d")
    out = lookup.loc[dates].reset_index(drop=True)
    out.index = ts.index
    out["hour"] = ts.dt.hour.astype(np.int8)
    out["dow"] = ts.dt.dayofweek.astype(np.int8)
    out["is_weekend"] = (out["dow"] >= 5).astype(np.int8)
    out["month"] = ts.dt.month.astype(np.int8)
    return out


def station_features(station_ids: pd.Series, stations: pd.DataFrame) -> pd.DataFrame:
    meta = stations.set_index("id")
    codes = {sid: i for i, sid in enumerate(sorted(meta.index))}
    cats = {c: i for i, c in enumerate(sorted(meta["category"].unique()))}
    sid = station_ids.astype(str)
    return pd.DataFrame({
        "station_code": sid.map(codes).astype(np.int16),
        "category_code": sid.map(meta["category"]).map(cats).astype(np.int8),
        "n_lines": sid.map(meta["lines"].str.count(r"\|") + 1).astype(np.int8),
    }, index=station_ids.index)


def lag_features(df: pd.DataFrame) -> pd.DataFrame:
    """Lags computed per station on an hourly grid. df must contain all operating hours."""
    # pivot to a dense (timestamp x station) matrix so "168 hours ago" is exact even
    # though the metro is closed at night (closed hours are simply absent -> NaN)
    wide = df.pivot(index="timestamp", columns="station_id", values="footfall")
    full_index = pd.date_range(wide.index.min(), wide.index.max(), freq="h")
    wide = wide.reindex(full_index)

    shifted = {lag: wide.shift(lag) for lag in LAGS}
    stack = np.stack([shifted[l].to_numpy(dtype=float) for l in LAGS])  # (4, T, S)
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", RuntimeWarning)  # all-NaN slices during the first 4 weeks
        mean4 = pd.DataFrame(np.nanmean(stack, axis=0), index=wide.index, columns=wide.columns)
        std4 = pd.DataFrame(np.nanstd(stack, axis=0), index=wide.index, columns=wide.columns)

    def back_to_long(w: pd.DataFrame, name: str) -> pd.Series:
        s = w.stack(future_stack=True)
        s.index.names = ["timestamp", "station_id"]
        return s.rename(name)

    lagged = pd.concat([
        back_to_long(shifted[WEEK], "lag_168"),
        back_to_long(shifted[2 * WEEK], "lag_336"),
        back_to_long(mean4, "same_hour_mean_4w"),
        back_to_long(std4, "same_hour_std_4w"),
    ], axis=1).reset_index()
    lagged["station_id"] = lagged["station_id"].astype(str)
    key = df[["timestamp", "station_id"]].assign(station_id=lambda x: x["station_id"].astype(str))
    merged = key.merge(lagged, on=["timestamp", "station_id"], how="left")
    merged.index = df.index
    return merged[["lag_168", "lag_336", "same_hour_mean_4w", "same_hour_std_4w"]]


def build_matrix(df: pd.DataFrame, stations: pd.DataFrame) -> pd.DataFrame:
    """df: columns timestamp, station_id, footfall (footfall may be NaN for future rows)."""
    out = pd.concat([
        df[["timestamp", "station_id", "footfall"]],
        station_features(df["station_id"], stations),
        calendar_features(df["timestamp"]),
        lag_features(df),
    ], axis=1)
    return out
