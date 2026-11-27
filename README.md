# Delhi Metro Smart Router

A routing API for the Delhi Metro that finds the **shortest, fastest, fewest-interchange or least-crowded** route between two stations, prices it using the real DMRC fare slabs, and understands plain-English trip requests such as *"I'm at Hauz Khas, need to reach the airport by 9 avoiding crowds"*.

**Live demo:**  https://delhi-metro-planner-2tp5.onrender.com

![Web page](docs/web_ui.png)

Open the web page at `http://localhost:8080` after starting the app (or at your Render URL once deployed).

Two services:

| Service | Language | What it does |
|---|---|---|
| `metro-router` | Java 21, Spring Boot | Graph routing (state-space Dijkstra), fares, natural-language `/ask` endpoint (LLM + rule-based fallback), and the web page (`src/main/resources/static/index.html`) |
| `crowd-forecaster` | Python, scikit-learn, FastAPI | Forecasts hourly crowding at every station up to 7 days ahead, with calibrated 90% prediction intervals |

> Built on top of the classic "Delhi Metro App" console project (Graph + Heap + Dijkstra in a single `Main.java`), rewritten as a tested multi-service system.

---

## Architecture

```mermaid
flowchart LR
    U[User / client] -->|GET /route, POST /ask| R[metro-router<br/>Spring Boot :8080]
    R -->|parse free text| L[LLM API<br/>OpenAI-compatible]
    R -.->|no key / error| RB[Rule-based parser]
    R -->|POST /predict| C[crowd-forecaster<br/>FastAPI :8000]
    R -.->|service down / timeout| H[Heuristic crowd fallback]
    C --> M[(Gradient-boosting model<br/>+ conformal intervals)]
    R --> G[(Metro graph<br/>134 stations, 7 lines)]
```

Design principle: **the LLM only extracts fields** (from, to, preference, time). Routes, fares and crowd numbers always come from deterministic code or the trained model, so the LLM can't invent a route or a fare. Every external dependency (LLM, ML service) has a fallback, so the router always answers.

---

## Results

### Crowd forecasting: rolling-origin backtest (4 folds × 4 weeks, forecasts up to 7 days ahead)

| Method | WAPE | Peak-hour WAPE |
|---|---|---|
| Seasonal naive (same hour last week) | 14.1% | 13.6% |
| Seasonal average (last 4 weeks) | 11.3% | 10.9% |
| **Gradient boosting, Poisson loss** | **9.8%** | **9.6%** |

- **13.6% lower error** than the best baseline, and **31% lower** than seasonal naive.
- 90% conformal prediction intervals achieved **89.7% empirical coverage**.
- In the fold containing Diwali 2026 the model's WAPE was 9.6% vs 13.0% for the baseline: it learned the festival shopping surge from Diwali 2025.

![Forecast vs actual](docs/forecast_example.png)

Full report: [`crowd-forecaster/reports/backtest_report.md`](crowd-forecaster/reports/backtest_report.md)

> ⚠️ **The ridership data is simulated.** Station-hour ridership isn't public at this granularity, so `crowd/simulate.py` generates data with documented, realistic structure (rush hours by station type, weekends, holidays, Holi, pre-Diwali shopping, monsoon, growth trend, and random stadium events the model *can't* see). The pipeline is real; the accuracy numbers show it works on structured data, not real-world DMRC accuracy.

### Natural-language parsing (`/ask`): 25 labelled queries in `eval/ask_eval.jsonl`

| Parser | From | To | Mode | Full match |
|---|---|---|---|---|
| Rule-based (regex + fuzzy matching) | 88% | 88% | 92% | **84%** |
| LLM | run `eval/eval_ask.py` with your key and fill this in | | | |

The rule-based misses are reversed phrasing ("to X from Y"), Hinglish ("Akshardham se Rajouri Garden jaana hai") and paraphrased preferences ("without changing lines"), which is exactly where an LLM helps.

### Routing performance

134 stations, 142 track segments, 14 interchanges. Average route query: **~0.05 ms** (1,980 random queries, single thread).

---

## API

### `GET /api/v1/route`

```
GET /api/v1/route?from=Vishwavidyalaya&to=Nehru Place&mode=FASTEST&at=2026-12-01T09:00:00
```

```json
{
  "from": "Vishwavidyalaya",
  "to": "Nehru Place",
  "mode": "FASTEST",
  "distanceKm": 18.7,
  "estimatedMinutes": 46.0,
  "interchanges": 1,
  "fareInr": 43,
  "fareSlab": "12-21 km",
  "summary": "About 46 min, 18.7 km, 1 interchange, fare Rs 43.",
  "steps": [
    "Board the Yellow Line at Vishwavidyalaya towards Millennium City Centre Gurugram; ride 9 stops to Central Secretariat (~22 min)",
    "Change to the Violet Line at Central Secretariat towards Badarpur Border; ride 7 stops to Nehru Place (~19 min)"
  ],
  "legs": ["..."]
}
```

`mode` = `SHORTEST` | `FASTEST` | `FEWEST_INTERCHANGES` | `LEAST_CROWDED`. Station names are fuzzy-matched (`cp`, `hauz khaas`, `airport` all work). Unknown or ambiguous names return `404` with suggestions.

### Other endpoints

| Endpoint | Purpose |
|---|---|
| `GET /api/v1/route/compare?from=..&to=..` | Same trip under all four modes, side by side |
| `GET /api/v1/fare?from=..&to=..` | Fare only (weekday / Sunday-holiday slabs) |
| `POST /api/v1/ask` `{"query": "..."}` | Natural-language trip request → route + plain-English answer |
| `GET /api/v1/stations` | All stations with lines and interchange flag |
| `POST :8000/predict` | Crowd forecast for a list of stations at a time |
| `GET :8000/stations/{id}/day?day=2026-12-01` | 24-hour crowd forecast for one station |
| `GET :8000/docs` | Interactive Swagger UI |

---

## Run it

### With Docker (everything)

```bash
cp .env.example .env          # optional: add an LLM key for /ask
docker compose up --build     # first build trains the model (~2 min)
curl "http://localhost:8080/api/v1/route?from=Saket&to=Kashmere%20Gate&mode=LEAST_CROWDED"
```

### Without Docker

```bash
# 1. Python crowd service
cd crowd-forecaster
pip install -r requirements.txt
python -m crowd.train                       # simulate data, backtest, train, save model
uvicorn crowd.service:app --port 8000

# 2. Java router (new terminal)
cd metro-router
export CROWD_SERVICE_URL=http://localhost:8000   # omit to use the heuristic fallback
export LLM_API_KEY=...                           # optional
mvn spring-boot:run
```

### Tests

```bash
cd metro-router && mvn test        # routing, heap, fares, fuzzy matching, parsers, API integration
cd crowd-forecaster && pytest -q   # simulator, leakage checks, conformal coverage, backtest, API
```

CI runs both on every push (`.github/workflows/ci.yml`).

---

## Project structure

```
scripts/build_network.py        stations + connections defined once, CSVs generated (data as code)
metro-router/
  domain/        Station, Connection, Line, MetroGraph (adjacency list, BFS connectivity check)
  algo/          MinHeap (hand-written), RouteFinder (state-space Dijkstra), RouteMode, TravelTimeModel
  fare/          FareCalculator (DMRC distance slabs, Sunday/holiday fares)
  crowd/         CrowdProvider interface, HTTP client with timeout+cache+fallback, heuristic baseline
  ai/            StationMatcher (Levenshtein), RuleBasedTripParser, LlmTripParser
  service/       RoutePlanner (orchestration), TripDescriber (directions text)
  api/           REST controllers, DTOs, error handling
crowd-forecaster/
  crowd/simulate.py     synthetic ridership with realistic structure
  crowd/features.py     calendar + leakage-safe lag features
  crowd/model.py        baselines, Poisson GBM, rolling backtest, split conformal intervals
  crowd/predictor.py    serving-time feature rebuild + fallbacks
  crowd/service.py      FastAPI app
eval/                   labelled /ask queries + evaluation script
```

---

## Limitations and next steps

- Network is a **subset** (134 of ~290 stations); distances are approximate. Next: load official DMRC GTFS data.
- Line terminals in directions reflect the subset (e.g. Blue Line shows "towards Botanical Garden").
- LEAST_CROWDED uses the crowd forecast at departure time for every station; a time-dependent version would use the forecast at the time you actually *reach* each station.
- Airport Express has its own fare table, which isn't modelled (the API flags it).
- Fare slabs are from the August 2025 revision; check the DMRC website before relying on them.

## Credits

Original console project idea: Delhi Metro Rail App (Java, Graph + Heap + Dijkstra). This repository is a ground-up rewrite with new routing, fares, ML and API layers.
