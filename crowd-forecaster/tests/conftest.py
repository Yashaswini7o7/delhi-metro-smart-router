import sys
from datetime import date
from pathlib import Path

import pandas as pd
import pytest

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from crowd.features import build_matrix  # noqa: E402
from crowd.simulate import simulate  # noqa: E402


@pytest.fixture(scope="session")
def stations() -> pd.DataFrame:
    all_st = pd.read_csv(ROOT / "data" / "stations.csv")
    # small but varied subset keeps tests fast
    keep = ["RAJIV_CHOWK", "HAUZ_KHAS", "SAKET", "NEHRU_PLACE", "IGI_AIRPORT", "VISHWAVIDYALAYA",
            "ASHRAM", "JLN_STADIUM"]
    return all_st[all_st["id"].isin(keep)].reset_index(drop=True)


@pytest.fixture(scope="session")
def sim(stations) -> pd.DataFrame:
    return simulate(stations, date(2026, 6, 1), date(2026, 8, 31), seed=1)


@pytest.fixture(scope="session")
def matrix(sim, stations) -> pd.DataFrame:
    return build_matrix(sim, stations)
