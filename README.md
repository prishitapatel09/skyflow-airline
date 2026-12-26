# Skyflow ✈️
A flight booking web app: search flights, book a seat, manage your booking.

## Run it (you only need Docker)

```bash
docker compose up --build
```

Then open http://localhost:3000. Emails land in a fake inbox at http://localhost:8025.

This starts 7 containers: the website (nginx), the backend (Spring Boot), PostgreSQL, Redis,
RabbitMQ, Mailpit and the Stripe CLI. Stop them with `docker compose down`; the database is kept.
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
docker compose stop frontend backend
docker compose up -d postgres redis rabbitmq mailpit
STRIPE_FORWARD_TO=http://host.docker.internal:8080/api/stripe/webhook docker compose up -d --no-deps stripe
```

Then `./mvnw spring-boot:run` in `backend/`, `npm run dev` in `frontend/`, and open http://localhost:5173.

## Tests

| What | Command |
|---|---|
| Backend (127 tests, needs Docker) | `./mvnw test` in `backend/` |
| Frontend (93 tests) | `npm test` in `frontend/` |
| Whole app in a real browser (Playwright) | `docker compose up --build -d`, then `npm run test:e2e` in `frontend/` (first time: `npx playwright install chromium-headless-shell`) |

GitHub Actions runs all of these on every pull request and every push to `main`
([ci.yml](.github/workflows/ci.yml)). When everything passes on `main`, the two Docker images are
published to GitHub's container registry, tagged with the commit ID.

## Version 1 — core user flows
1. Search flights by origin, destination and date
2. Choose a flight and book it with passenger details
3. View or cancel my booking with a booking reference

## Out of scope (for now)
Payments, seat maps, loyalty points, multi-city trips

## Main things (nouns) in the system
Airport, Flight, Booking, Passenger