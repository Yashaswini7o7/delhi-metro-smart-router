# Study Guide: what to learn so you can own this project

Interviewers don't ask "what did you build?"; they ask **"why did you do it this way?"** and **"what would break?"** This guide lists what to study, in order, which file each topic lives in, and the questions you should be able to answer without notes.

**Priority labels:** 🔴 must know cold · 🟡 should be able to explain · 🟢 nice to know

---

## Suggested 4-week plan

| Week | Focus | Goal by end of week |
|---|---|---|
| 1 | Graphs, Dijkstra, heaps (Part 1) | Re-implement `RouteFinder` from memory on paper; explain the state-space trick |
| 2 | Java backend: Spring Boot, REST, testing (Part 2) | Run the app, call every endpoint, add one new endpoint yourself |
| 3 | Time-series ML (Part 3) | Explain leakage, backtesting, WAPE, conformal intervals; change one feature and re-run the backtest |
| 4 | LLM integration + system design (Parts 4-5) | Run `/ask` with a free LLM key, fill in the LLM row of the eval table, rehearse the pitch |

---

## Part 1: Data structures and algorithms (Java)

Files: `algo/MinHeap.java`, `algo/RouteFinder.java`, `domain/MetroGraph.java`, `ai/StationMatcher.java`

| Topic | Priority | What to know |
|---|---|---|
| Graph representation | 🔴 | Adjacency list vs matrix. Why a list here: the metro graph is sparse (each station has 2-6 neighbours), so a list is O(V+E) memory vs O(V²) |
| BFS | 🔴 | Used in `unreachableFrom()` to check every station is reachable at startup. Know why BFS rather than DFS (either works for reachability; BFS gives fewest hops) |
| Dijkstra | 🔴 | Greedy, uses a min-heap, O((V+E) log V). **Fails with negative edges**. Why the first time you pop the target its distance is final |
| Binary heap | 🔴 | Array layout (children 2i+1, 2i+2), sift-up / sift-down, O(log n) add/poll. Be able to code it |
| Lazy deletion | 🟡 | Instead of decrease-key, push a duplicate entry and skip stale ones on poll. Trade-off: heap can grow to O(E) entries, but code is much simpler |
| **State-space search** | 🔴 | The key idea of this project. State = (station, current line). Needed because plain Dijkstra on stations can't count interchanges. Practise explaining it with a 3-station drawing (see `RouteFinderTest.toyGraph`) |
| Multi-objective routing | 🟡 | Same algorithm, different cost function per mode. FEWEST_INTERCHANGES uses a huge weight per interchange (= lexicographic ordering: interchanges first, then time) |
| Edit distance (Levenshtein) | 🟡 | DP table, O(n·m). The code uses two rolling rows for O(m) memory. Used to fix typos like "hauz khaas" |
| A* search | 🟢 | Dijkstra + a heuristic (e.g. straight-line distance / max speed). Common follow-up: "how would you make it faster on a city-wide network?" |

**Questions to practise**
1. Why can't plain Dijkstra on stations minimise interchanges? *(Arriving at Rajiv Chowk on Yellow vs Blue looks identical, so you can't know whether the next edge is a line change.)*
2. What's the size of your state space? *(Sum over stations of lines at that station ≈ V + number of interchange-line pairs. Still linear.)*
3. Why does the SHORTEST mode add a tiny cost for interchanges? *(Tie-breaking: equal-distance routes prefer fewer changes.)*
4. Would BFS work instead of Dijkstra? *(Only if all edges had equal weight. Distances differ, so no.)*
5. How would you support "avoid this station" (e.g. closed for maintenance)? *(Skip its edges during relaxation; no algorithm change.)*

---

## Part 2: Backend engineering (Java + Spring Boot)

Files: `api/*`, `config/MetroConfig.java`, `crowd/HttpCrowdProvider.java`, `data/NetworkLoader.java`, `src/test/*`

| Topic | Priority | What to know |
|---|---|---|
| REST basics | 🔴 | GET vs POST, query params vs JSON body, status codes (200, 400, 404, 500, 503) and when this API returns each |
| Spring Boot essentials | 🔴 | `@RestController`, `@RequestParam`, `@RequestBody`, `@Configuration` + `@Bean`, constructor injection, `application.yml` + env-variable overrides |
| Dependency injection | 🔴 | Why `RoutePlanner` takes its dependencies in the constructor: easy to swap (heuristic vs ML crowd provider) and easy to test |
| Interfaces / strategy pattern | 🔴 | `CrowdProvider` and `TripIntentParser` each have two implementations chosen at startup. Know why this matters for fallbacks |
| Validation + error handling | 🟡 | `@Valid`, `@NotBlank`, `@RestControllerAdvice` turning exceptions into consistent JSON errors |
| Calling other services | 🔴 | `java.net.http.HttpClient`, **timeouts**, **fallback on failure**, **caching** by hour bucket. "What if the ML service is slow?" is a guaranteed question |
| Records & immutability | 🟡 | Java records for `Station`, `Route`, DTOs; `List.copyOf` for defensive copies |
| Testing | 🔴 | Unit tests (JUnit 5) vs integration tests (`@SpringBootTest` + MockMvc). Why the toy-graph test is better than only testing on the real network |
| Docker & Compose | 🟡 | Multi-stage Dockerfile (build image vs small runtime image), service-to-service networking (`http://crowd:8000`) |
| CI | 🟢 | GitHub Actions runs both test suites on every push |
| Data as code | 🟡 | `scripts/build_network.py` generates CSVs from line sequences, so a one-way edge or a typo can't happen; `NetworkLoader` validates connectivity at startup (fail fast) |

**Questions to practise**
1. The crowd service is down. What happens? *(Timeout after 2-3 s, falls back to the heuristic, response says `crowdSource: "heuristic (ml service unavailable)"`.)*
2. Why cache forecasts by hour? *(The forecast is hourly, so every request in the same hour would get the same answer; this saves model calls and latency.)* What's the weakness of the current cache? *(It's cleared wholesale; an LRU with TTL would be better.)*
3. Why are DTOs separate from domain classes? *(The public API stays stable while internals change.)*
4. How would you scale this to 10,000 requests/sec? *(Routing is ~0.05 ms and stateless, so run more instances behind a load balancer; precompute popular routes; shared cache like Redis for forecasts.)*
5. Why does fare use the SHORTEST distance even for a FASTEST route? *(That's DMRC's rule; it's a business-logic detail worth showing you noticed.)*

---

## Part 3: Machine learning and forecasting (Python)

Files: `crowd/simulate.py`, `crowd/features.py`, `crowd/model.py`, `crowd/predictor.py`, `reports/backtest_report.md`

| Topic | Priority | What to know |
|---|---|---|
| Problem framing | 🔴 | Target = footfall per station per hour. Horizon = up to 7 days. Output = expected value + 90% interval + crowd level (prediction ÷ that station's 95th-percentile footfall) |
| Baselines first | 🔴 | Seasonal naive (lag 168) and seasonal average (4-week mean). A model is only worth having if it beats these. **Say this in every interview** |
| Time-series features | 🔴 | Calendar features (hour, weekday, holidays, festivals), lag features, rolling stats |
| **Target leakage** | 🔴 | Why every lag is ≥ 168 h: at forecast time you only know data up to "now". `lag_24` would score great in a backtest and be useless for next-week forecasts. Test: `test_no_lag_feature_peeks_into_the_last_week` |
| Rolling-origin backtesting | 🔴 | Train on the past, test on the next window, move forward. **Never random train/test splits for time series** (they leak the future into training) |
| Gradient boosting | 🔴 | Trees built sequentially, each fitting the previous trees' errors. Know learning rate, number of trees, leaf size, regularisation, and overfitting signs |
| Poisson loss | 🟡 | Footfall is a non-negative count whose variance grows with its mean; Poisson deviance fits that better than squared error and never predicts negatives |
| Categorical features | 🟡 | Station ID as a native categorical in `HistGradientBoostingRegressor`, vs one-hot encoding (134 columns) |
| Metrics | 🔴 | MAE, RMSE, **WAPE** = Σ\|error\| / Σactual. Why not MAPE: it explodes on near-zero hours like 5 am. Peak-hour WAPE matters most for commuters |
| **Conformal prediction** | 🟡 | Split conformal: hold out a calibration window, compute error scores, take the (1-α) quantile, add it as ± around new predictions. Guarantees ~90% coverage if the future behaves like the calibration data. Scores are scaled by √prediction, so intervals are narrow at 6 am and wide at 9 am |
| Distribution shift | 🟡 | Why coverage varies by fold (86.8%-93.3%): festivals and events change the error distribution |
| Fallback forecasting | 🟢 | Beyond 7 days the lag features don't exist, so the predictor falls back to a station × weekday × hour profile, and says so (`method` field) |
| Synthetic data | 🔴 | Be upfront: the data is simulated, here's how, and why the pipeline transfers to real data. Interviewers respect honesty; they punish being caught out |

**Questions to practise**
1. Why not use a random 80/20 split? *(Neighbouring hours are highly correlated, so random splits leak future information and give over-optimistic scores.)*
2. Your model only beats the seasonal average by ~14%. Is it worth it? *(Discuss: the baseline is strong because the data is very regular; the gain is concentrated in festivals and holidays, which are exactly when crowd advice matters; the cost is one extra service. Mention fold 4 / Diwali.)*
3. Where does the model fail? *(Stadium event evenings: there's no event-calendar feature. Fix: add an events feed as a feature.)*
4. How would you know if the model degrades in production? *(Log predictions and actuals, track rolling WAPE and interval coverage, alert on drift, retrain on a schedule.)*
5. What does "90% interval with 89.7% coverage" mean? *(About 9 in 10 actual values fell inside the predicted range on unseen weeks, so the intervals are honest.)*
6. Why gradient boosting and not an LSTM? *(Tabular features, ~1.4M rows, strong seasonality: GBMs are fast, accurate and explainable here. Deep models help most with long raw sequences or many related series and more data.)*

---

## Part 4: LLM integration

Files: `ai/LlmTripParser.java`, `ai/RuleBasedTripParser.java`, `api/AskController.java`, `eval/`

| Topic | Priority | What to know |
|---|---|---|
| Structured extraction | 🔴 | The LLM turns text into JSON fields; it never produces the answer itself. That's how you prevent hallucinated routes/fares |
| Prompt design | 🟡 | Explicit schema, allowed values for `mode`, the station list in the prompt so the model maps "CP" → "Rajiv Chowk", "never invent stations" |
| JSON mode + temperature 0 | 🟡 | Parseable, repeatable output |
| Validation of LLM output | 🔴 | Unknown mode → default; missing from/to → fall back to rules; station names still go through `StationMatcher` |
| Fallbacks | 🔴 | No key / timeout / bad JSON → rule-based parser. The app works for anyone who clones it |
| OpenAI-compatible APIs | 🟢 | One client works with OpenAI, Groq, Gemini, Ollama by changing base URL + model |
| **Evaluating LLM features** | 🔴 | `eval/ask_eval.jsonl` + `eval/eval_ask.py`: per-field accuracy, full-match accuracy, latency. Rules baseline = 84%. **Your task: run it with an LLM key and report the improvement** |
| Cost & latency | 🟡 | The LLM adds hundreds of ms and costs money per call; the rule parser is ~free. A real system might try rules first and call the LLM only when rules fail (a cost router) |

**Questions to practise**
1. How do you stop the LLM from making up a station? *(It only extracts; every name is re-matched against the real station list; unknown names return suggestions.)*
2. How do you know the LLM version is better? *(Same labelled set, same metrics, compare against the rule baseline; also look at which cases flipped.)*
3. What if the LLM API is down? *(Falls back to rules; `parsedBy` in the response shows which path was used.)*

---

## Part 5: System design and the pitch

**60-second pitch (memorise the structure, not the words):**
> "I rebuilt a basic Dijkstra metro app into a two-service system. The Java service models the Delhi Metro as a graph and runs a state-space Dijkstra, tracking which line you're on, so it can optimise for distance, time, fewest interchanges or least crowding. The Python service forecasts hourly crowding at every station up to a week ahead. It beats seasonal baselines by about 14% WAPE in a rolling backtest and gives conformal prediction intervals with ~90% coverage. There's also a natural-language endpoint where an LLM extracts the trip details, but all routes and fares come from deterministic code, with fallbacks if the LLM or the ML service is down. Everything is tested and runs with one Docker Compose command."

**Design discussion topics:** why two services instead of one (independent scaling and deployment, best language per job) vs the cost (network calls, more moving parts); what happens when each part fails; how you'd go to real GTFS data and real ridership; time-dependent crowd routing.

---

## Your hands-on tasks (do these, then the project is truly yours)

1. ✅ Run both test suites and the Docker setup.
2. Get a free LLM key, run `eval/eval_ask.py` in both modes, and fill in the LLM row of the README table.
3. Add one feature yourself, for example:
   - `GET /api/v1/route?avoid=RAJIV_CHOWK` (skip a station during search), or
   - a `MAX_ONE_CHANGE` mode, or
   - an `is_event_day` feature for JLN Stadium; re-run the backtest and report whether event-evening error drops.
4. Replace the station subset with official DMRC GTFS data (stretch goal; great interview story).
5. Update your resume bullet with *your* final numbers.

## Resume bullets (update the numbers after your own runs)

- Built a multi-objective Delhi Metro routing API (Java 21, Spring Boot) using state-space Dijkstra over 134 stations and 7 lines, supporting shortest, fastest, fewest-interchange and least-crowded routes with ~0.05 ms average query latency.
- Developed a station-level crowd forecasting service (Python, scikit-learn, FastAPI) with leakage-safe lag features and rolling-origin backtesting; reduced WAPE by 14% vs seasonal baselines with 90% conformal prediction intervals (89.7% coverage).
- Added an LLM-powered natural-language trip endpoint with structured JSON extraction and deterministic routing; built a labelled eval set to benchmark it against a rule-based parser (84% baseline full-match accuracy), with timeouts and fallbacks across services.
