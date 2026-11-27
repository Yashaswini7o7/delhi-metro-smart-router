"""
Plots one held-out week of forecasts vs actuals for a station (used in the README).

    python -m crowd.plot_example --station RAJIV_CHOWK

The final model is trained WITHOUT the last 28 days (they're the conformal
calibration window), so the last week is out-of-sample for the model.
"""
from __future__ import annotations

import argparse
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402

from .features import FEATURES, build_matrix  # noqa: E402
from .model import interval  # noqa: E402
from .predictor import Artifact  # noqa: E402
from .simulate import default_window, simulate  # noqa: E402

HERE = Path(__file__).resolve().parent.parent
ACTUAL, FORECAST = "#257de0", "#f47230"
TEXT, TEXT_2, GRID = "#191919", "#666666", "#e6e6e6"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--station", default="RAJIV_CHOWK")
    ap.add_argument("--model", default=str(HERE / "artifacts" / "model.joblib"))
    ap.add_argument("--out", default=str(HERE.parent / "docs" / "forecast_example.png"))
    args = ap.parse_args()

    art = Artifact.load(args.model)
    stations = pd.read_csv(HERE / "data" / "stations.csv")
    # same seed + window as training -> identical simulated data
    df = simulate(stations, *default_window(today=(art.data_end + pd.Timedelta(days=1)).date()))
    m = build_matrix(df, stations)
    week = m[(m["station_id"] == args.station) & (m["timestamp"] > art.data_end - pd.Timedelta(days=7))].copy()
    week["pred"] = art.model.predict(week[FEATURES])
    week["lo"], week["hi"] = interval(week["pred"].to_numpy(), art.q)

    # reindex to a continuous hourly grid so closed night hours break the lines
    grid = pd.date_range(week["timestamp"].min(), week["timestamp"].max(), freq="h")
    w = week.set_index("timestamp").reindex(grid)

    name = stations.set_index("id").loc[args.station, "name"]
    wape = np.abs(week["footfall"] - week["pred"]).sum() / week["footfall"].sum()
    coverage = ((week["footfall"] >= week["lo"]) & (week["footfall"] <= week["hi"])).mean()

    fig, ax = plt.subplots(figsize=(11, 4.2), dpi=150)
    ax.fill_between(w.index, w["lo"], w["hi"], color=FORECAST, alpha=0.16, linewidth=0, label="90% interval")
    ax.plot(w.index, w["footfall"], color=ACTUAL, linewidth=2, label="Actual")
    ax.plot(w.index, w["pred"], color=FORECAST, linewidth=2, linestyle=(0, (4, 2)), label="Forecast")

    peak = week.loc[week["footfall"].idxmax()]
    ax.annotate("Actual", (peak["timestamp"], peak["footfall"]), xytext=(8, -4),
                textcoords="offset points", color=TEXT, fontsize=9)
    ax.annotate("Forecast", (peak["timestamp"], peak["pred"]), xytext=(-58, -4),
                textcoords="offset points", color=TEXT, fontsize=9)

    ax.set_title(f"{name}: 7-day-ahead forecast vs actual (held-out week)", loc="left", color=TEXT, fontsize=12, pad=20)
    ax.text(0, 1.01, f"WAPE {wape:.1%}  ·  90% interval coverage {coverage:.0%}  ·  synthetic data",
            transform=ax.transAxes, color=TEXT_2, fontsize=9, va="bottom")
    ax.set_xlim(w.index.min(), w.index.max())
    ax.set_ylabel("Passengers per hour", color=TEXT_2)
    ax.grid(axis="y", color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    for side in ("top", "right", "left"):
        ax.spines[side].set_visible(False)
    ax.spines["bottom"].set_color("#cccccc")
    ax.tick_params(colors=TEXT_2, labelsize=9, length=0)
    ax.xaxis.set_major_formatter(matplotlib.dates.DateFormatter("%a %d %b"))
    ax.set_ylim(bottom=0)
    ax.legend(loc="upper left", bbox_to_anchor=(0, -0.1), ncol=3, frameon=False, fontsize=9, labelcolor=TEXT)
    fig.tight_layout()
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(args.out, facecolor="white")
    print(f"saved {args.out}  (WAPE {wape:.3f}, coverage {coverage:.3f})")


if __name__ == "__main__":
    main()
