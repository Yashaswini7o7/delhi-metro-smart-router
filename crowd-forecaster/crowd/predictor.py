"""
Serving-time prediction logic, separate from FastAPI so it can be unit tested.

Given (station_ids, timestamp) it rebuilds exactly the same features the model
was trained on, using stored recent history for the lag features.
"""
from __future__ import annotations

import warnings
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

import joblib
import numpy as np
import pandas as pd

from .features import FEATURES, HORIZON_HOURS, LAGS, calendar_features, station_features
from .model import interval
from .simulate import OPERATING_HOURS


def crowd_label(level: float) -> str:
    if level < 0.35:
        return "LOW"
    return "MODERATE" if level < 0.65 else "HIGH"


@dataclass
class Artifact:
    model: object
    q: float
    alpha: float
    stations: pd.DataFrame
    capacity: dict          # station_id -> p95 footfall (defines crowd_level = 1.0)
    history: pd.Series      # footfall indexed by (station_id, timestamp), last ~5 weeks
    profile: pd.Series      # mean footfall by (station_id, dow, hour) - fallback beyond horizon
    data_end: pd.Timestamp
    trained_at: str
    backtest_summary: dict

    def save(self, path: str | Path) -> None:
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        joblib.dump(self, path)

    @staticmethod
    def load(path: str | Path) -> "Artifact":
        return joblib.load(path)


class Predictor:
    def __init__(self, art: Artifact):
        self.art = art
        self.known = set(art.stations["id"])

    def predict(self, station_ids: list[str], ts: datetime) -> dict:
        ts = pd.Timestamp(ts).floor("h")
        unknown = [s for s in station_ids if s not in self.known]
        ids = [s for s in station_ids if s in self.known]
        horizon_h = (ts - self.art.data_end) / pd.Timedelta(hours=1)

        if ts.hour not in OPERATING_HOURS:
            preds = np.zeros(len(ids))
            method = "closed"
        elif horizon_h <= HORIZON_HOURS:
            preds = self._model_predict(ids, ts)
            method = "model"
        else:
            preds = self._profile_predict(ids, ts)
            method = "seasonal_profile_fallback"

        lo, hi = interval(preds, self.art.q)
        if method == "closed":
            lo, hi = np.zeros(len(ids)), np.zeros(len(ids))
        out = []
        for sid, p, l, h in zip(ids, preds, lo, hi):
            level = float(np.clip(p / self.art.capacity[sid], 0.0, 1.0))
            out.append({
                "station_id": sid,
                "expected_footfall": round(float(p), 1),
                "lower": round(float(l), 1),
                "upper": round(float(h), 1),
                "crowd_level": round(level, 3),
                "crowd_label": crowd_label(level),
            })
        return {
            "timestamp": ts.isoformat(),
            "method": method,
            "horizon_hours": round(float(horizon_h), 1),
            "interval_coverage_target": 1 - self.art.alpha,
            "predictions": out,
            "unknown_station_ids": unknown,
        }

    def _model_predict(self, ids: list[str], ts: pd.Timestamp) -> np.ndarray:
        if not ids:
            return np.zeros(0)
        idx = pd.Index(ids)
        frame = pd.DataFrame({"timestamp": [ts] * len(ids), "station_id": ids})
        lag_vals = np.stack([self._lookup(idx, ts - pd.Timedelta(hours=l)) for l in LAGS])  # (4, n)
        with warnings.catch_warnings(), np.errstate(all="ignore"):
            warnings.simplefilter("ignore", RuntimeWarning)
            mean4 = np.nanmean(lag_vals, axis=0)
            std4 = np.nanstd(lag_vals, axis=0)
        x = pd.concat([
            station_features(frame["station_id"], self.art.stations),
            calendar_features(frame["timestamp"]),
        ], axis=1)
        x["lag_168"] = lag_vals[0]
        x["lag_336"] = lag_vals[1]
        x["same_hour_mean_4w"] = mean4
        x["same_hour_std_4w"] = std4
        return np.maximum(self.art.model.predict(x[FEATURES]), 0.0)

    def _lookup(self, ids: pd.Index, ts: pd.Timestamp) -> np.ndarray:
        keys = pd.MultiIndex.from_arrays([ids, [ts] * len(ids)])
        return self.art.history.reindex(keys).to_numpy(dtype=float)

    def _profile_predict(self, ids: list[str], ts: pd.Timestamp) -> np.ndarray:
        keys = pd.MultiIndex.from_arrays([ids, [ts.dayofweek] * len(ids), [ts.hour] * len(ids)])
        return self.art.profile.reindex(keys).fillna(0.0).to_numpy(dtype=float)
