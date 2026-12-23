# Skyflow frontend

React + TypeScript website for Skyflow, built with Vite.

## Run it locally

1. Start the database (from the Skyflow folder): `docker compose up -d`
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

## Scripts

| Command | What it does |
|---|---|
| `npm run dev` | Dev server with instant reload |
| `npm run build` | Type-check with TypeScript, then build production files into `dist/` |
| `npm run lint` | Check the code for common mistakes (oxlint) |
| `npm run preview` | Serve the production build locally |
