#!/usr/bin/env python3
"""
Measures flight-search response times, to compare "without Redis" and "with Redis".

Fairest way: run two backends side by side, one with the cache and one without, and
ALTERNATE the runs (off, on, off, on...), so both see the same machine conditions
(a laptop changes CPU speed all the time):

    ./mvnw spring-boot:run                                                         # port 8080, cache on
    SKYFLOW_CACHE_ENABLED=false ./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
    python3 search_benchmark.py 8081    # without Redis
    python3 search_benchmark.py 8080    # with Redis

What it does (identical in both runs, fixed random seed):
- 50 different searches: 10 busy routes x 5 dates
- 3,000 warm-up requests, not counted (fills caches; Java compiles its hot code while running,
  so the first requests are always slower and would skew the result)
- 2,000 measured requests in random order, from 1 client, then from 10 clients at once
- times each request from sending it to receiving the whole answer (keep-alive connections)

Only the Python standard library: no installs needed.
"""
import http.client
import json
import random
import statistics
import sys
import threading
import time

HOST = "localhost"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
ROUTES = [("BOS", "LAX"), ("BOS", "ORD"), ("JFK", "SFO"), ("SFO", "JFK"), ("ORD", "SEA"),
          ("LAX", "BOS"), ("SEA", "BOS"), ("JFK", "ORD"), ("BOS", "SFO"), ("LAX", "JFK")]
DATES = ["2027-01-15", "2027-01-22", "2027-02-05", "2027-02-14", "2027-03-01"]
SEARCHES = [f"/api/flights?from={a}&to={b}&date={d}" for a, b in ROUTES for d in DATES]
WARM_UP, MEASURED, CLIENTS = 3000, 2000, 10


def run(paths):
    """Send the requests one after another on one connection; return each time in ms."""
    connection = http.client.HTTPConnection(HOST, PORT)
    times = []
    for path in paths:
        start = time.perf_counter()
        connection.request("GET", path)
        response = connection.getresponse()
        body = response.read()
        times.append((time.perf_counter() - start) * 1000)
        if response.status != 200 or not json.loads(body):
            sys.exit(f"Unexpected answer for {path}: {response.status}")
    connection.close()
    return times


def summary(times, seconds):
    ordered = sorted(times)
    pick = lambda p: ordered[min(len(ordered) - 1, int(len(ordered) * p))]
    return {"avg_ms": statistics.mean(times), "p50_ms": pick(0.50), "p95_ms": pick(0.95),
            "p99_ms": pick(0.99), "requests_per_s": len(times) / seconds}


def main():
    rng = random.Random(42)
    workload = [rng.choice(SEARCHES) for _ in range(MEASURED)]

    run([rng.choice(SEARCHES) for _ in range(WARM_UP)])

    start = time.perf_counter()
    one_client = summary(run(workload), time.perf_counter() - start)

    # 10 clients at once, each with its share of the same workload
    parts = [workload[i::CLIENTS] for i in range(CLIENTS)]
    results = [None] * CLIENTS
    def client(i):
        results[i] = run(parts[i])
    threads = [threading.Thread(target=client, args=(i,)) for i in range(CLIENTS)]
    start = time.perf_counter()
    for t in threads: t.start()
    for t in threads: t.join()
    ten_clients = summary([t for r in results for t in r], time.perf_counter() - start)

    print(json.dumps({"one_client": one_client, "ten_clients": ten_clients}, indent=2))


if __name__ == "__main__":
    main()
