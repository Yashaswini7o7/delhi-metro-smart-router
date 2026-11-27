"""
Model training, backtesting and uncertainty calibration.

Pipeline:
  1. Baselines first - a model is only interesting if it beats them:
       - seasonal naive:   same hour, same weekday, last week   (lag_168)
       - seasonal average: mean of the last 4 same-hour-same-weekday values
  2. Model: HistGradientBoostingRegressor with Poisson loss
       (footfall is a non-negative count whose variance grows with its mean;
        Poisson loss matches that better than squared error)
  3. Rolling-origin backtest (expanding window): train on the past, test on the
     next 4 weeks, move forward, repeat. Never a random train/test split for time series.
  4. Split conformal prediction intervals: calibrate on a held-out window
     right before the test window to get intervals with ~90% coverage.
"""
from __future__ import annotations

from dataclasses import dataclass

import numpy as np
import pandas as pd
from sklearn.ensemble import HistGradientBoostingRegressor

from .features import CATEGORICAL, FEATURES

PEAK_HOURS = {8, 9, 10, 17, 18, 19, 20}


def make_model(max_iter: int = 300) -> HistGradientBoostingRegressor:
    return HistGradientBoostingRegressor(
        loss="poisson",
        learning_rate=0.08,
        max_iter=max_iter,
        max_leaf_nodes=63,
        min_samples_leaf=40,
        l2_regularization=1.0,
        categorical_features=[FEATURES.index(c) for c in CATEGORICAL],
        random_state=0,
    )


# ---------------------------------------------------------------- metrics

def wape(y: np.ndarray, yhat: np.ndarray) -> float:
    """Weighted absolute percentage error = sum|error| / sum(actual).
    Preferred over MAPE here: MAPE explodes on near-zero early-morning hours."""
    return float(np.abs(y - yhat).sum() / max(np.abs(y).sum(), 1e-9))


def metrics(y: np.ndarray, yhat: np.ndarray, hours: np.ndarray) -> dict:
    peak = np.isin(hours, list(PEAK_HOURS))
    return {
        "mae": float(np.mean(np.abs(y - yhat))),
        "rmse": float(np.sqrt(np.mean((y - yhat) ** 2))),
        "wape": wape(y, yhat),
        "peak_wape": wape(y[peak], yhat[peak]),
    }


# ---------------------------------------------------------------- conformal

def _scale(yhat: np.ndarray) -> np.ndarray:
    # residuals of count data grow roughly with sqrt(mean) -> normalise by it,
    # so intervals are narrow at 6 am and wide at 9 am (adaptive width)
    return np.sqrt(np.maximum(yhat, 0.0) + 1.0)


def conformal_quantile(y_cal: np.ndarray, yhat_cal: np.ndarray, alpha: float = 0.1) -> float:
    scores = np.abs(y_cal - yhat_cal) / _scale(yhat_cal)
    n = len(scores)
    level = min(1.0, np.ceil((n + 1) * (1 - alpha)) / n)
    return float(np.quantile(scores, level, method="higher"))


def interval(yhat: np.ndarray, q: float) -> tuple[np.ndarray, np.ndarray]:
    half = q * _scale(yhat)
    return np.maximum(yhat - half, 0.0), yhat + half


# ---------------------------------------------------------------- backtest

@dataclass
class FoldResult:
    fold: int
    test_start: str
    test_end: str
    n_test: int
    model: dict
    seasonal_naive: dict
    seasonal_average: dict
    coverage: float
    avg_interval_width: float


def _xy(frame: pd.DataFrame) -> tuple[pd.DataFrame, np.ndarray]:
    return frame[FEATURES], frame["footfall"].to_numpy(dtype=float)


def backtest(matrix: pd.DataFrame, n_folds: int = 4, test_days: int = 28, calib_days: int = 28,
             alpha: float = 0.1, max_iter: int = 300) -> list[FoldResult]:
    """Expanding-window backtest. Each prediction only uses lags >= 168h old,
    i.e. it is a genuine up-to-7-days-ahead forecast."""
    data = matrix.dropna(subset=["lag_168"])
    end = data["timestamp"].max().normalize() + pd.Timedelta(days=1)
    results = []
    for k in range(n_folds):
        test_end = end - pd.Timedelta(days=test_days * (n_folds - 1 - k))
        test_start = test_end - pd.Timedelta(days=test_days)
        calib_start = test_start - pd.Timedelta(days=calib_days)

        train = data[data["timestamp"] < calib_start]
        calib = data[(data["timestamp"] >= calib_start) & (data["timestamp"] < test_start)]
        test = data[(data["timestamp"] >= test_start) & (data["timestamp"] < test_end)]

        model = make_model(max_iter)
        model.fit(*_xy(train))
        x_cal, y_cal = _xy(calib)
        q = conformal_quantile(y_cal, model.predict(x_cal), alpha)

        x_test, y_test = _xy(test)
        pred = model.predict(x_test)
        lo, hi = interval(pred, q)
        hours = test["hour"].to_numpy()

        results.append(FoldResult(
            fold=k + 1,
            test_start=str(test_start.date()),
            test_end=str((test_end - pd.Timedelta(days=1)).date()),
            n_test=len(test),
            model=metrics(y_test, pred, hours),
            seasonal_naive=metrics(y_test, test["lag_168"].to_numpy(), hours),
            seasonal_average=metrics(y_test, test["same_hour_mean_4w"].to_numpy(), hours),
            coverage=float(np.mean((y_test >= lo) & (y_test <= hi))),
            avg_interval_width=float(np.mean(hi - lo)),
        ))
    return results


def fit_final(matrix: pd.DataFrame, calib_days: int = 28, alpha: float = 0.1, max_iter: int = 300):
    """Train on everything except the last `calib_days`, calibrate conformal q on those days."""
    data = matrix.dropna(subset=["lag_168"])
    calib_start = data["timestamp"].max().normalize() - pd.Timedelta(days=calib_days - 1)
    train = data[data["timestamp"] < calib_start]
    calib = data[data["timestamp"] >= calib_start]
    model = make_model(max_iter)
    model.fit(*_xy(train))
    x_cal, y_cal = _xy(calib)
    q = conformal_quantile(y_cal, model.predict(x_cal), alpha)
    return model, q
