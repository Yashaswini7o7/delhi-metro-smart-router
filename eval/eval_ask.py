"""
Evaluates the /ask endpoint on a labelled set of trip queries.

Run the router once WITHOUT an LLM key and once WITH one, then compare:

    python eval/eval_ask.py --url http://localhost:8080 --out eval/results_rules.json
    python eval/eval_ask.py --url http://localhost:8080 --out eval/results_llm.json

Reports per-field accuracy (from / to / mode) and full-match accuracy, plus
latency percentiles. No dependencies beyond the standard library.
"""
from __future__ import annotations

import argparse
import json
import statistics
import time
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent


def ask(url: str, query: str) -> tuple[dict | None, float]:
    req = urllib.request.Request(f"{url}/api/v1/ask", data=json.dumps({"query": query}).encode(),
                                 headers={"Content-Type": "application/json"}, method="POST")
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            body = json.loads(r.read())
    except urllib.error.HTTPError:
        body = None
    return body, (time.perf_counter() - t0) * 1000


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default="http://localhost:8080")
    ap.add_argument("--data", default=str(HERE / "ask_eval.jsonl"))
    ap.add_argument("--out", default=None)
    args = ap.parse_args()

    cases = [json.loads(line) for line in Path(args.data).read_text().splitlines() if line.strip()]
    rows, latencies = [], []
    for c in cases:
        body, ms = ask(args.url, c["query"])
        latencies.append(ms)
        u = (body or {}).get("understood") or {}
        row = {
            "query": c["query"],
            "parsed_by": u.get("parsedBy"),
            "from_ok": u.get("from") == c["from"],
            "to_ok": u.get("to") == c["to"],
            "mode_ok": u.get("mode") == c["mode"],
            "got": u,
        }
        row["all_ok"] = row["from_ok"] and row["to_ok"] and row["mode_ok"]
        rows.append(row)
        print(("OK   " if row["all_ok"] else "MISS ") + c["query"] + ("" if row["all_ok"] else f"   -> {u}"))

    n = len(rows)
    summary = {
        "n": n,
        "from_accuracy": sum(r["from_ok"] for r in rows) / n,
        "to_accuracy": sum(r["to_ok"] for r in rows) / n,
        "mode_accuracy": sum(r["mode_ok"] for r in rows) / n,
        "full_match_accuracy": sum(r["all_ok"] for r in rows) / n,
        "latency_ms_p50": statistics.median(latencies),
        "latency_ms_max": max(latencies),
        "parsed_by": sorted({r["parsed_by"] for r in rows if r["parsed_by"]}),
    }
    print(json.dumps(summary, indent=2))
    if args.out:
        Path(args.out).write_text(json.dumps({"summary": summary, "rows": rows}, indent=2))


if __name__ == "__main__":
    main()
