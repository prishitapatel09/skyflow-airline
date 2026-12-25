# Redis cache: measured before/after (Phase 7C)

Measured on 2026-12-24 with `search_benchmark.py`, on an Apple M3 Max laptop
(the backend, PostgreSQL 17 and Redis 8 all running locally; Postgres and Redis in Docker).
Data: 8,650 flights (the demo flights + the original samples).

## Method
- Two backends side by side: port 8080 with the cache, port 8081 without
  (`SKYFLOW_CACHE_ENABLED=false`). Same code, same database.
- Runs **alternated** off/on, 4 rounds each, so both modes saw the same machine conditions.
  The numbers below are the **median of the 4 rounds**.
- Each run: 3,000 warm-up requests (not counted), then 2,000 measured searches over
  50 different searches (10 routes x 5 dates), fixed random order.
- Redis served 99.6% of the cached-mode searches (27,890 hits, 110 misses).

## Result: 10 clients searching at once

| | Without Redis | With Redis | Change |
|---|---|---|---|
| Average response time | 2.33 ms | 1.17 ms | **50% faster** |
| Median (p50) | 2.22 ms | 0.98 ms | **56% faster** |
| p95 | 3.44 ms | 2.02 ms | **41% faster** |
| Throughput | 4,238 req/s | 8,349 req/s | **~2x (+97%)** |

The ranges did not overlap: without Redis 2.25 to 2.38 ms average, with Redis 1.10 to 1.31 ms.

## What this does NOT show
- **One client at a time:** results swung from 0.5 to 4.4 ms between rounds in *both*
  modes (the laptop changes CPU speed when it's mostly idle), more than the cache's effect.
  Not reported as a result.
- **A remote or busy database:** here Postgres runs on the same machine and holds
  everything in memory, so a database query is already fast. A real database
  over the network usually makes a cache matter more, but that wasn't measured here.
- These are times for the whole HTTP request (security filters, JSON...), not only the
  database part, which is why the gain isn't bigger.
