import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // Dev proxy: the browser only talks to Vite (5173). Any request starting
    // with /api is forwarded to the Spring Boot backend (8080), so the browser
    // never makes a cross-origin call and we don't need CORS in development.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  // Vitest (npm test) reuses this same config
  test: {
    include: ['src/**/*.test.{ts,tsx}'], // e2e/ belongs to Playwright, not Vitest
    environment: 'jsdom', // a fake browser inside Node: no real Chrome needed
    setupFiles: ['./src/test/setup.ts'],
    // Pretend the computer is in Los Angeles, so tests prove flight times stay
    // airport-local (a Boston 8:00 AM flight must not turn into 5:00 AM).
    env: { TZ: 'America/Los_Angeles' },
    mockReset: true, // every test starts with fresh fakes
  },
})
