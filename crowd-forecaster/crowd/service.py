"""
FastAPI service exposing the crowd forecaster.

    uvicorn crowd.service:app --port 8000
    open http://localhost:8000/docs   (interactive Swagger UI, generated automatically)
"""
from __future__ import annotations

import os
from datetime import date, datetime, time
from pathlib import Path

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from .predictor import Artifact, Predictor

MODEL_PATH = os.getenv("MODEL_PATH", str(Path(__file__).resolve().parent.parent / "artifacts" / "model.joblib"))

app = FastAPI(title="Delhi Metro Crowd Forecaster", version="1.0.0")
_predictor: Predictor | None = None


def predictor() -> Predictor:
    global _predictor
    if _predictor is None:
        if not Path(MODEL_PATH).exists():
            raise HTTPException(503, f"Model not trained yet. Run: python -m crowd.train (expected {MODEL_PATH})")
        _predictor = Predictor(Artifact.load(MODEL_PATH))
    return _predictor


class PredictRequest(BaseModel):
    station_ids: list[str] = Field(..., min_length=1, max_length=500, examples=[["RAJIV_CHOWK", "HAUZ_KHAS"]])
    timestamp: datetime = Field(..., examples=["2026-12-01T09:00:00"])


class StationPrediction(BaseModel):
    station_id: str
    expected_footfall: float
    lower: float
    upper: float
    crowd_level: float
    crowd_label: str


class PredictResponse(BaseModel):
    timestamp: str
    method: str
    horizon_hours: float
    interval_coverage_target: float
    predictions: list[StationPrediction]
    unknown_station_ids: list[str]


@app.get("/health")
def health() -> dict:
    p = predictor()
    return {
        "status": "ok",
        "trained_at": p.art.trained_at,
        "data_end": str(p.art.data_end),
        "backtest": p.art.backtest_summary,
    }


@app.post("/predict", response_model=PredictResponse)
def predict(req: PredictRequest) -> dict:
    return predictor().predict(req.station_ids, req.timestamp)


@app.get("/stations/{station_id}/day")
def day_profile(station_id: str, day: date) -> dict:
    """Hour-by-hour forecast for one station on one day - handy for a chart."""
    p = predictor()
    if station_id not in p.known:
        raise HTTPException(404, f"Unknown station {station_id}")
    hours = []
    for h in range(24):
        r = p.predict([station_id], datetime.combine(day, time(hour=h)))
        hours.append({"hour": h, "method": r["method"], **r["predictions"][0]})
    return {"station_id": station_id, "day": str(day), "hours": hours}
