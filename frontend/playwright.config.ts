import { defineConfig, devices } from '@playwright/test'

// Runs against a full stack in demo mode with the offline mock AI:
//   CI:    docker compose --profile app up  → E2E_BASE_URL=http://localhost:3000
//   local: backend with the demo profile + `npm run dev` → default http://localhost:5173
export default defineConfig({
  testDir: './e2e',
  globalSetup: './e2e/global-setup.ts',
  // The tests share one seeded demo workspace and the job queue, so they run one at a time.
  workers: 1,
  fullyParallel: false,
  retries: process.env.CI ? 1 : 0,
  timeout: 60_000,
  expect: { timeout: 15_000 },
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5173',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
})
