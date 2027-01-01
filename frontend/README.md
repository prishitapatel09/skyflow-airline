# Skyflow frontend

React + TypeScript website for Skyflow, built with Vite.

## Run it locally (for coding)

Just want to see the site? Use `docker compose up --build`, see the main [README](../README.md).

1. Start the database and the other helpers: see "Daily coding" in the [developer guide](../docs/DEVELOPMENT.md)
2. Start the backend (from `backend/`): `./mvnw spring-boot:run`
3. Start the frontend (from `frontend/`):
   ```bash
   npm install
   npm run dev
   ```
4. Open http://localhost:5173

In development, Vite forwards every `/api/...` request to the backend on
`localhost:8080` (see `vite.config.ts`), so the browser never makes a
cross-origin call.

## Pages

| URL | Page |
|---|---|
| `/?from=BOS&to=LAX&date=2027-01-10` | Flight search (the search is kept in the URL, so it can be shared) |
| `/book/{flightId}` | Book a flight: passengers → seats held for 10 minutes (countdown) → pay (test mode) → confirmation |
| `/manage` | Look up or cancel a booking (reference + last name; never put in the URL) |
| `/login?next=…`, `/signup?next=…` | Log in / create an account, then go to `next` (only paths on this site) |
| `/my-bookings` | Bookings made while logged in; guests are sent to `/login` |
| anything else | Page not found |

This is a single-page app: when it is hosted, the server must answer every
non-`/api` path with `index.html` ("SPA fallback") so that refreshing
`/book/6` works. Vite's dev and preview servers already do this. In Docker,
`nginx.conf` does it.

## Code layout

| Folder | What's in it |
|---|---|
| `src/api/` | Types for the backend's JSON, the fetch helper, one function per endpoint |
| `src/auth/` | Who is logged in (`useAuth()`), and the safe `?next=` check |
| `src/pages/` | One component per URL |
| `src/components/` | Smaller pieces the pages are built from |
| `src/test/` | Test setup, sample data and a render helper; tests sit next to the code as `*.test.ts(x)` |

Tests run in jsdom (a fake browser) with the backend replaced by fakes
(`vi.mock('../api/skyflow')`), and with the time zone set to Los Angeles to
prove flight times stay airport-local.

Logging in: the backend puts the login token (a JWT) in an HttpOnly cookie,
so this code never sees or stores it. On startup the app asks
`GET /api/auth/me` who is logged in.

## Scripts

| Command | What it does |
|---|---|
| `npm run dev` | Dev server with instant reload |
| `npm run build` | Type-check with TypeScript, then build production files into `dist/` |
| `npm run lint` | Check the code for common mistakes (oxlint) |
| `npm test` | Run all frontend tests once (Vitest + React Testing Library, fake backend) |
| `npm run test:watch` | Re-run tests automatically while you edit |
| `npm run test:e2e` | A real browser uses the whole running app (Playwright, tests in `e2e/`) |
| `npm run preview` | Serve the production build locally |
