import { defineConfig, devices } from '@playwright/test';

/**
 * E2E config. Runs against an already-running stack (infra + apps), it does NOT start one.
 *   Start the stack first, then:  npx playwright test
 * Override the target with BASE_URL, e.g. BASE_URL=http://localhost:3001
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 45_000,
  expect: { timeout: 10_000 },
  // Tests share one backend and create real claims; keep them serial and deterministic.
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env.BASE_URL ?? 'http://localhost:3001',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    // Video needs a separate ffmpeg download, which fails behind a TLS-inspecting proxy.
    // Traces + screenshots are enough to debug. Set to 'retain-on-failure' once ffmpeg is installed.
    video: 'off',
  },
  // Fails fast with one clear message if the stack is not up, instead of dozens of confusing failures.
  globalSetup: './e2e/support/global-setup.ts',
  // Default: Playwright's bundled Chromium (install once with `npx playwright install chromium`).
  // Behind a TLS-inspecting corporate proxy that download can fail; use a browser already on the machine:
  //   BROWSER_CHANNEL=msedge   (or chrome)
  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        ...(process.env.BROWSER_CHANNEL ? { channel: process.env.BROWSER_CHANNEL } : {}),
      },
    },
  ],
});
