# Crowd forecaster - backtest report

Data: synthetic hourly footfall, 134 stations, 2025-06-05 to 2026-11-26 (1,374,840 station-hours).
Forecast setting: up to 7 days ahead (all lag features are >= 168 h old).
Method: expanding-window backtest, 4-week test windows, 4-week conformal calibration window.

## Average over folds

| Method | WAPE | Peak-hour WAPE | MAE |
|---|---|---|---|
| Seasonal naive (same hour last week) | 14.1% | 13.6% | 80.7 |
| Seasonal average (last 4 weeks) | 11.3% | 10.9% | 64.9 |
| **Gradient boosting (Poisson)** | **9.8%** | **9.6%** | **55.9** |

Relative WAPE improvement over the best baseline: 13.6%

90% conformal interval: empirical coverage **89.7%**, average width 196 passengers/hour.

## Per fold

| Fold | Test window | Model WAPE | Seasonal avg WAPE | Coverage |
|---|---|---|---|---|
| 1 | 2026-08-07 to 2026-09-03 | 10.3% | 11.7% | 87.5% |
| 2 | 2026-09-04 to 2026-10-01 | 8.9% | 9.5% | 93.3% |
| 3 | 2026-10-02 to 2026-10-29 | 10.4% | 11.1% | 86.8% |
| 4 | 2026-10-30 to 2026-11-26 | 9.6% | 13.0% | 91.4% |

## Caveats
- The data is simulated (see `crowd/simulate.py`); numbers show the pipeline works, not real-world Delhi Metro accuracy.
- Stadium event evenings are deliberately unpredictable from the features (no event calendar), so they show up as the largest errors - a realistic failure mode to discuss.
