"""API tests. Skipped automatically if FastAPI isn't installed."""
import pytest

pytest.importorskip("fastapi")
pytest.importorskip("httpx")

from fastapi.testclient import TestClient  # noqa: E402

import crowd.service as service  # noqa: E402
from crowd.model import fit_final  # noqa: E402
from crowd.predictor import Artifact, Predictor  # noqa: E402


@pytest.fixture(scope="module")
def client(matrix, sim, stations):
    model, q = fit_final(matrix, calib_days=14, max_iter=40)
    s = sim.assign(station_id=sim["station_id"].astype(str))
    art = Artifact(
        model=model, q=q, alpha=0.1, stations=stations,
        capacity=s.groupby("station_id")["footfall"].quantile(0.95).to_dict(),
        history=s.set_index(["station_id", "timestamp"])["footfall"].astype(float),
        profile=s.assign(dow=s["timestamp"].dt.dayofweek, hour=s["timestamp"].dt.hour)
                 .groupby(["station_id", "dow", "hour"])["footfall"].mean(),
        data_end=sim["timestamp"].max(), trained_at="test", backtest_summary={})
    service._predictor = Predictor(art)
    yield TestClient(service.app)
    service._predictor = None


def test_health(client):
    assert client.get("/health").json()["status"] == "ok"


def test_predict(client):
    r = client.post("/predict", json={"station_ids": ["RAJIV_CHOWK", "SAKET"], "timestamp": "2026-09-01T09:00:00"})
    assert r.status_code == 200
    body = r.json()
    assert body["method"] == "model"
    assert len(body["predictions"]) == 2


def test_predict_validates_input(client):
    assert client.post("/predict", json={"station_ids": [], "timestamp": "2026-09-01T09:00:00"}).status_code == 422


def test_day_profile(client):
    r = client.get("/stations/SAKET/day", params={"day": "2026-09-01"})
    assert r.status_code == 200
    assert len(r.json()["hours"]) == 24
    assert client.get("/stations/NOPE/day", params={"day": "2026-09-01"}).status_code == 404
