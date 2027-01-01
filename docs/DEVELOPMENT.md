# Skyflow for developers

How to run, test and host it. For what Skyflow is, see the [README](../README.md).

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

## Run it on Kubernetes

Kubernetes also looks after the app: it restarts a crashed or frozen copy, and updates the copies one by one.
You need Docker, `kubectl` and [k3d](https://k3d.io) (`brew install kubectl k3d`). It runs next to the
Docker version with its own database, but stop that one first (`docker compose stop`) to save memory.

```bash
./k8s/up.sh
```

Then open http://localhost:3100. Emails: http://mail.localhost:3100. After changing code, run it again:
only what changed is replaced, one copy at a time.

| I want to | Command |
|---|---|
| See all copies | `kubectl -n skyflow get pods` |
| Read the backends' logs | `kubectl -n skyflow logs -l app=backend --prefix -f` |
| Go back to the previous version | `kubectl -n skyflow rollout undo statefulset/backend` |
| Pause it (data stays) | `k3d cluster stop skyflow` |
| Delete it **with its data** | `k3d cluster delete skyflow` |

The files in [k8s/](../k8s/) explain each part. Passwords are random and exist only inside the cluster; the
Stripe test keys come from `backend/.env`. Kubernetes keeps 3 backends *alive*; our own election still
decides which one runs the background jobs.

## See how it's doing (monitoring)

```bash
docker compose --profile monitoring up --build
```

Then open the dashboard at http://localhost:3001. Two more containers run for this:

- **Prometheus** asks every part for its numbers every 5 seconds and saves them for a week.
- **Grafana** draws them, and sends an email when something is wrong: a part is down, the database is
  gone, many requests fail, pages are slow, there is no leader, or emails are stuck.
  The emails land in the fake inbox at http://localhost:8025.

Try it: `docker kill skyflow-db`, and look at the inbox about half a minute later. Repair it with
`docker start skyflow-db`.

**Find out what happened to one request:** every answer has a header `X-Request-Id`, and the same ID is
on all log lines of that request: `docker compose logs | grep <the ID>`. (It doesn't follow the email,
which is sent later by another program.)

**Online** there is no Prometheus: asking for numbers all the time would keep the server awake, and then
it isn't free any more. Instead, [live-check.yml](../.github/workflows/live-check.yml) tries the live site
once a day, and GitHub sends an email if that fails. The page with the numbers is switched off there.

## Put it online

The online version is made to cost almost nothing: it **sleeps when nobody visits**.

| Part | Where | When nobody visits |
|---|---|---|
| Website | Vercel, which also passes `/api` on to Azure | always there (only files) |
| Backend, email service and Redis | one app on Azure Container Apps, at most 1 copy | asleep after 5 minutes |
| PostgreSQL | Neon | asleep, data is kept |
| RabbitMQ | CloudAMQP | always there |

The price: the first visitor waits while the backend starts (measured: 19 and 29 seconds).
Payments use Stripe's test mode, and emails are switched off (sending real ones needs an own domain).

1. Make free accounts at Azure, Neon, CloudAMQP and Vercel, then run `az login` and `gh auth login`.
2. Run `./azure/setup.sh`. It creates everything in Azure, asks for the secrets and stores them there.
3. In `frontend/`: `npx vercel link`. Then store `VERCEL_ORG_ID`, `VERCEL_PROJECT_ID` (both in
   `frontend/.vercel/project.json`) and a `VERCEL_TOKEN` as GitHub Actions secrets, and the website's
   address as the variable `SITE_URL`.

From then on every push to `main` goes online by itself, after all tests have passed.
GitHub needs no Azure password for that: it identifies itself with a short-lived token (OIDC).
Delete it all with `az group delete --name skyflow-airline`.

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
  Rules and reasoning: [ElectionNode.java](../backend/src/main/java/com/skyflow/api/election/ElectionNode.java).
  It is inspired by Raft's leader election; it is not full Raft (no replicated log).
- The **email service** is a separate program without a database. It takes jobs from RabbitMQ and asks
  a backend for the details over gRPC ([contract](../proto/booking_email.proto)).
- Row locks in PostgreSQL keep the jobs correct even if two leaders ever overlapped. The election
  only avoids doing the same work three times.

## Tests

| What | Command |
|---|---|
| Backend (146 tests, needs Docker) | `./mvnw test` in `backend/` |
| Email service (9 tests, needs Docker) | `./mvnw test` in `email-service/` |
| Frontend (98 tests) | `npm test` in `frontend/` |
| Whole app in a real browser (Playwright) | `docker compose up --build -d`, then `npm run test:e2e` in `frontend/` (first time: `npx playwright install chromium-headless-shell`) |
| Crash, freeze, update and roll back on Kubernetes | `./k8s/up.sh`, then `python3 tools/failover/kubernetes_test.py` |
| Kill the leader and the email service on purpose | `docker compose up --build -d`, then `python3 tools/failover/failover_test.py` |

GitHub Actions runs all of these on every pull request and every push to `main`
([ci.yml](../.github/workflows/ci.yml)). When everything passes on `main`, the three Docker images are
published to GitHub's container registry, tagged with the commit ID, and then put online.
