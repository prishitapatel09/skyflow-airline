# Skyflow ✈️
A flight booking web app: search flights, book a seat, manage your booking.

## Run it (you only need Docker)

```bash
docker compose up --build
```

Then open http://localhost:3000. Emails land in a fake inbox at http://localhost:8025.

This starts 10 containers: the website (nginx), 3 copies of the backend (Spring Boot), the email
service, PostgreSQL, Redis, RabbitMQ, Mailpit and the Stripe CLI. Stop them with `docker compose down`; the database is kept.
(`docker compose down -v` also deletes the data.)

**Payments** need your own free Stripe *test* keys. Without them everything else works.
1. Copy `backend/.env.example` to `backend/.env` and paste in the two API keys.
2. Print the webhook secret and paste that in too:
   ```bash
   docker compose run --rm --no-deps stripe 'STRIPE_API_KEY=$STRIPE_SECRET_KEY stripe listen --print-secret'
   ```
3. Run `docker compose up --build` again.

## Daily coding (instant reload)

Run only the helpers in Docker, and our code directly on your computer (Java 25, Node 20.19+):

```bash
docker compose stop frontend backend-1 backend-2 backend-3
docker compose up -d postgres redis rabbitmq mailpit
STRIPE_FORWARD_TO=http://host.docker.internal:8080/api/stripe/webhook docker compose up -d --no-deps stripe
BACKEND_GRPC_TARGET=dns:///host.docker.internal:9090 SKYFLOW_SITE_URL=http://localhost:5173 docker compose up -d --build --no-deps email-service
```

Then `./mvnw spring-boot:run` in `backend/`, `npm run dev` in `frontend/`, and open http://localhost:5173.

## How the parts work together

- **3 backend copies** share the customers' requests. They elect one **leader** over gRPC, and only
  the leader runs the background jobs (releasing unpaid seats, passing emails to RabbitMQ). If it
  dies, another copy takes over within a few seconds.
  Rules and reasoning: [ElectionNode.java](backend/src/main/java/com/skyflow/api/election/ElectionNode.java).
  It is inspired by Raft's leader election; it is not full Raft (no replicated log).
- The **email service** is a separate program without a database. It takes jobs from RabbitMQ and asks
  a backend for the details over gRPC ([contract](proto/booking_email.proto)).
- Row locks in PostgreSQL keep the jobs correct even if two leaders ever overlapped. The election
  only avoids doing the same work three times.

## Tests

| What | Command |
|---|---|
| Backend (135 tests, needs Docker) | `./mvnw test` in `backend/` |
| Email service (8 tests, needs Docker) | `./mvnw test` in `email-service/` |
| Frontend (93 tests) | `npm test` in `frontend/` |
| Whole app in a real browser (Playwright) | `docker compose up --build -d`, then `npm run test:e2e` in `frontend/` (first time: `npx playwright install chromium-headless-shell`) |
| Kill the leader and the email service on purpose | `docker compose up --build -d`, then `python3 tools/failover/failover_test.py` |

GitHub Actions runs all of these on every pull request and every push to `main`
([ci.yml](.github/workflows/ci.yml)). When everything passes on `main`, the three Docker images are
published to GitHub's container registry, tagged with the commit ID.

## Version 1 — core user flows
1. Search flights by origin, destination and date
2. Choose a flight and book it with passenger details
3. View or cancel my booking with a booking reference

## Out of scope (for now)
Payments, seat maps, loyalty points, multi-city trips

## Main things (nouns) in the system
Airport, Flight, Booking, Passenger