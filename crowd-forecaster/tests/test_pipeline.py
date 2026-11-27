from datetime import datetime

import numpy as np
import pandas as pd

from crowd.features import FEATURES
from crowd.model import backtest, conformal_quantile, interval, wape
from crowd.simulate import OPERATING_HOURS, hourly_profile


# ---------------------------------------------------------------- simulator

def test_simulation_shape_and_values(sim, stations):
    days = sim["timestamp"].dt.normalize().nunique()
    assert len(sim) == len(stations) * days * len(OPERATING_HOURS)
    assert (sim["footfall"] >= 0).all()


def test_office_station_is_quieter_on_sunday(sim):
    rc = sim[sim["station_id"] == "RAJIV_CHOWK"]
    weekday = rc[rc["timestamp"].dt.dayofweek < 5]["footfall"].mean()
    sunday = rc[rc["timestamp"].dt.dayofweek == 6]["footfall"].mean()
    assert sunday < 0.6 * weekday


def test_office_profile_peaks_at_rush_hour():
    prof = hourly_profile("OFFICE")
    assert int(np.argmax(prof)) in (9, 10)


# ---------------------------------------------------------------- features

def test_lag_168_is_exactly_one_week_earlier(matrix, sim):
    row = matrix[(matrix["station_id"] == "SAKET") & (matrix["timestamp"] == pd.Timestamp("2026-08-20 09:00"))].iloc[0]
    week_ago = sim[(sim["station_id"] == "SAKET") & (sim["timestamp"] == pd.Timestamp("2026-08-13 09:00"))]
    assert row["lag_168"] == week_ago["footfall"].iloc[0]


def test_no_lag_feature_peeks_into_the_last_week(matrix):
    # first week has no lag_168 at all -> proves lags are >= 168h old
    first_week = matrix[matrix["timestamp"] < matrix["timestamp"].min() + pd.Timedelta(days=7)]
    assert first_week["lag_168"].isna().all()
    assert set(FEATURES).issubset(matrix.columns)


# ---------------------------------------------------------------- model

def test_wape():
    assert wape(np.array([10.0, 10.0]), np.array([12.0, 8.0])) == 0.2


def test_conformal_interval_covers_about_90_percent():
    rng = np.random.default_rng(0)
    yhat = rng.uniform(50, 500, 20_000)
    y = rng.poisson(yhat).astype(float)
    q = conformal_quantile(y[:10_000], yhat[:10_000], alpha=0.1)
    lo, hi = interval(yhat[10_000:], q)
    coverage = np.mean((y[10_000:] >= lo) & (y[10_000:] <= hi))
    assert 0.88 <= coverage <= 0.92


def test_model_beats_seasonal_naive_in_backtest(matrix):
    folds = backtest(matrix, n_folds=1, test_days=14, calib_days=14, max_iter=60)
    f = folds[0]
    assert f.model["wape"] < f.seasonal_naive["wape"]
    assert 0.75 <= f.coverage <= 1.0


# ---------------------------------------------------------------- predictor

def test_predictor_end_to_end(matrix, sim, stations):
    from crowd.model import fit_final
    from crowd.predictor import Artifact, Predictor

    model, q = fit_final(matrix, calib_days=14, max_iter=60)
    end = sim["timestamp"].max()
    hist = sim.assign(station_id=sim["station_id"].astype(str)).set_index(["station_id", "timestamp"])["footfall"].astype(float)
    prof = sim.assign(station_id=sim["station_id"].astype(str), dow=sim["timestamp"].dt.dayofweek,
                      hour=sim["timestamp"].dt.hour).groupby(["station_id", "dow", "hour"])["footfall"].mean()
    cap = sim.assign(station_id=sim["station_id"].astype(str)).groupby("station_id")["footfall"].quantile(0.95).to_dict()
    p = Predictor(Artifact(model, q, 0.1, stations, cap, hist, prof, end, "test", {}))

    r = p.predict(["RAJIV_CHOWK", "SAKET", "NOT_A_STATION"], datetime(2026, 9, 1, 9))
    assert r["method"] == "model"
    assert r["unknown_station_ids"] == ["NOT_A_STATION"]
    for pred in r["predictions"]:
        assert 0.0 <= pred["crowd_level"] <= 1.0
        assert pred["lower"] <= pred["expected_footfall"] <= pred["upper"]

    assert p.predict(["SAKET"], datetime(2026, 9, 1, 3))["method"] == "closed"
    assert p.predict(["SAKET"], datetime(2026, 10, 15, 9))["method"] == "seasonal_profile_fallback"
