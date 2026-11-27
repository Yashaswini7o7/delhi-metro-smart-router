"""
End-to-end training pipeline:  simulate -> features -> backtest -> final fit -> save.

    python -m crowd.train                 # full run (~1-3 min)
    python -m crowd.train --days 120 --folds 2 --max-iter 100   # quick run
"""
from __future__ import annotations

import argparse
import json
import time
from dataclasses import asdict
from datetime import datetime
from pathlib import Path

import numpy as np
import pandas as pd

from .features import build_matrix
from .model import backtest, fit_final
from .predictor import Artifact
from .simulate import default_window, simulate

HERE = Path(__file__).resolve().parent.parent


def summarise(folds) -> dict:
    def avg(key, field):
        return float(np.mean([getattr(f, key)[field] for f in folds]))

    return {
        "folds": len(folds),
        "model_wape": avg("model", "wape"),
        "seasonal_naive_wape": avg("seasonal_naive", "wape"),
        "seasonal_average_wape": avg("seasonal_average", "wape"),
        "model_peak_wape": avg("model", "peak_wape"),
        "seasonal_average_peak_wape": avg("seasonal_average", "peak_wape"),
        "model_mae": avg("model", "mae"),
        "seasonal_average_mae": avg("seasonal_average", "mae"),
        "interval_coverage": float(np.mean([f.coverage for f in folds])),
        "avg_interval_width": float(np.mean([f.avg_interval_width for f in folds])),
    }


def write_report(path: Path, folds, summary: dict, n_rows: int, n_stations: int, window) -> None:
    lines = [
        "# Crowd forecaster - backtest report",
        "",
        f"Data: synthetic hourly footfall, {n_stations} stations, {window[0]} to {window[1]} "
        f"({n_rows:,} station-hours).",
        "Forecast setting: up to 7 days ahead (all lag features are >= 168 h old).",
        "Method: expanding-window backtest, 4-week test windows, 4-week conformal calibration window.",
        "",
        "## Average over folds",
        "",
        "| Method | WAPE | Peak-hour WAPE | MAE |",
        "|---|---|---|---|",
        f"| Seasonal naive (same hour last week) | {summary['seasonal_naive_wape']:.1%} | "
        f"{np.mean([f.seasonal_naive['peak_wape'] for f in folds]):.1%} | "
        f"{np.mean([f.seasonal_naive['mae'] for f in folds]):.1f} |",
        f"| Seasonal average (last 4 weeks) | {summary['seasonal_average_wape']:.1%} | "
        f"{summary['seasonal_average_peak_wape']:.1%} | {summary['seasonal_average_mae']:.1f} |",
        f"| **Gradient boosting (Poisson)** | **{summary['model_wape']:.1%}** | "
        f"**{summary['model_peak_wape']:.1%}** | **{summary['model_mae']:.1f}** |",
        "",
        f"Relative WAPE improvement over the best baseline: "
        f"{1 - summary['model_wape'] / min(summary['seasonal_naive_wape'], summary['seasonal_average_wape']):.1%}",
        "",
        f"90% conformal interval: empirical coverage **{summary['interval_coverage']:.1%}**, "
        f"average width {summary['avg_interval_width']:.0f} passengers/hour.",
        "",
        "## Per fold",
        "",
        "| Fold | Test window | Model WAPE | Seasonal avg WAPE | Coverage |",
        "|---|---|---|---|---|",
    ]
    for f in folds:
        lines.append(f"| {f.fold} | {f.test_start} to {f.test_end} | {f.model['wape']:.1%} | "
                     f"{f.seasonal_average['wape']:.1%} | {f.coverage:.1%} |")
    lines += [
        "",
        "## Caveats",
        "- The data is simulated (see `crowd/simulate.py`); numbers show the pipeline works, "
        "not real-world Delhi Metro accuracy.",
        "- Stadium event evenings are deliberately unpredictable from the features (no event calendar), "
        "so they show up as the largest errors - a realistic failure mode to discuss.",
    ]
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--days", type=int, default=540)
    ap.add_argument("--folds", type=int, default=4)
    ap.add_argument("--max-iter", type=int, default=300)
    ap.add_argument("--out", default=str(HERE / "artifacts" / "model.joblib"))
    ap.add_argument("--stations", default=str(HERE / "data" / "stations.csv"))
    args = ap.parse_args()

    t0 = time.time()
    stations = pd.read_csv(args.stations)
    window = default_window(days=args.days)
    print(f"[1/4] simulating {len(stations)} stations, {window[0]} .. {window[1]}")
    df = simulate(stations, *window)

    print(f"[2/4] building features for {len(df):,} rows")
    matrix = build_matrix(df, stations)

    print(f"[3/4] backtesting ({args.folds} folds)")
    folds = backtest(matrix, n_folds=args.folds, max_iter=args.max_iter)
    summary = summarise(folds)
    for f in folds:
        print(f"   fold {f.fold} {f.test_start}..{f.test_end}: model WAPE {f.model['wape']:.3f} | "
              f"seasonal avg {f.seasonal_average['wape']:.3f} | naive {f.seasonal_naive['wape']:.3f} | "
              f"coverage {f.coverage:.3f}")

    print("[4/4] fitting final model + conformal calibration")
    model, q = fit_final(matrix, max_iter=args.max_iter)

    data_end = df["timestamp"].max()
    recent = df[df["timestamp"] > data_end - pd.Timedelta(days=35)]
    history = recent.assign(station_id=recent["station_id"].astype(str)) \
        .set_index(["station_id", "timestamp"])["footfall"].astype(float)
    last8 = df[df["timestamp"] > data_end - pd.Timedelta(days=56)].assign(
        station_id=lambda x: x["station_id"].astype(str),
        dow=lambda x: x["timestamp"].dt.dayofweek, hour=lambda x: x["timestamp"].dt.hour)
    profile = last8.groupby(["station_id", "dow", "hour"])["footfall"].mean()
    capacity = df.assign(station_id=df["station_id"].astype(str)) \
        .groupby("station_id")["footfall"].quantile(0.95).clip(lower=1.0).to_dict()

    Artifact(model=model, q=q, alpha=0.1, stations=stations, capacity=capacity, history=history,
             profile=profile, data_end=data_end, trained_at=datetime.now().isoformat(timespec="seconds"),
             backtest_summary=summary).save(args.out)

    out_dir = Path(args.out).parent
    (out_dir / "metrics.json").write_text(json.dumps(
        {"summary": summary, "folds": [asdict(f) for f in folds], "conformal_q": q}, indent=2))
    write_report(HERE / "reports" / "backtest_report.md", folds, summary, len(df), len(stations), window)
    print(json.dumps(summary, indent=2))
    print(f"saved {args.out} in {time.time() - t0:.0f}s")


if __name__ == "__main__":
    main()
