# Skyflow ✈️

An airline booking website: search flights, book a seat, pay, and manage your trip.

### 👉 Try it live: **[skyflow-airline.vercel.app](https://skyflow-airline.vercel.app)**

> ⏳ **The first load can take about 30 seconds.** Skyflow runs on free and student hosting, so the
> server sleeps when nobody is visiting. Once it's awake, it's fast.
>
> 💳 **Please don't use a real card.** Pay with the test card `4242 4242 4242 4242`, expiry `12/30`,
> CVC `123`, ZIP `02115`. No real money moves.
>
> 📧 **No emails are sent from the live site.** Your confirmation shows on the page and in *My bookings*.

![Skyflow showing flights from Boston to Los Angeles](docs/skyflow.png)

## What you can do

- 🔍 Search flights for the next 3 months
- 💺 Hold a seat for 10 minutes while you pay
- 💳 Pay by card (Stripe test mode)
- 👤 Book as a guest, or sign up and see all your bookings
- ❌ Cancel a booking and get a (test) refund

## The interesting problems

| Problem | How Skyflow solves it |
|---|---|
| Two people want the last seat | The database checks and takes the seat in one single step, so only one of them gets it |
| Someone never pays | The seat goes back on sale after 10 minutes |
| Someone clicks "Pay" twice | They are charged only once |
| The email server is slow or down | Emails wait in a queue and are sent later, so booking still works |
| The same searches come again and again | Results are remembered for a minute: **50% faster** on average ([how I measured it](tools/benchmark/RESULTS.md)) |
| A server crashes | Another copy takes over within seconds (tested with Docker and Kubernetes) |

## How it works

```mermaid
flowchart LR
    You([You]) --> Web["Website<br/>React"]
    Web --> API["Backend<br/>Java, Spring Boot"]
    API --> DB[("Bookings<br/>PostgreSQL")]
    API --> Cache[("Fast memory<br/>Redis")]
    API <--> Pay["Payments<br/>Stripe"]
    API --> Queue["Waiting line<br/>RabbitMQ"]
    Queue --> Mail["Email service<br/>Java"]
```

## Built with

- **Website:** React, TypeScript
- **Backend:** Java 25, Spring Boot, gRPC
- **Data and messages:** PostgreSQL, Redis, RabbitMQ
- **Running it:** Docker, Kubernetes, GitHub Actions
- **Live site:** Vercel (website), Azure (backend), Neon (database), CloudAMQP (messages)

Every change goes through about 250 automatic tests, and tests that crash servers on purpose, before
it goes live.

## Run it yourself

You only need Docker:

```bash
docker compose up --build
```

Then open http://localhost:3000. Here emails do work: read them at http://localhost:8025.

Payments, Kubernetes, tests and hosting: see the **[developer guide](docs/DEVELOPMENT.md)**.

---

Skyflow is a student project, not a real airline.
