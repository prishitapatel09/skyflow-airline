import { defineConfig } from '@playwright/test'

// End-to-end tests (Phase 10): a real browser uses the whole app, started with
// "docker compose up --build". Nothing is faked here, unlike in "npm test".
export default defineConfig({
  testDir: './e2e',
  // Another address: E2E_BASE_URL=http://localhost:5173 npm run test:e2e
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure', // a step-by-step recording, to see what went wrong
  },
  forbidOnly: !!process.env.CI, // a forgotten test.only would silently skip the rest
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : 'list',
})
