import { defineConfig } from "@playwright/test";

const browserName = process.env.TINYCLASS_E2E_BROWSER || "chromium";
if (browserName !== "chromium" && browserName !== "webkit") {
  throw new Error("TINYCLASS_E2E_BROWSER must be chromium or webkit");
}

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 45_000,
  expect: { timeout: 10_000 },
  reporter: "list",
  use: {
    baseURL: "http://127.0.0.1:5174",
    browserName,
    headless: true,
    viewport: { width: 1440, height: 1000 },
    trace: "off",
  },
  webServer: [
    {
      command: "node ../Backend/scripts/start-e2e-backend.mjs",
      url: "http://127.0.0.1:18080/api/v1/health",
      reuseExistingServer: false,
      timeout: 90_000,
      stdout: "ignore",
      stderr: "pipe",
    },
    {
      command:
        "node node_modules/vite/bin/vite.js preview --host 127.0.0.1 --port 5174 --strictPort",
      url: "http://127.0.0.1:5174",
      reuseExistingServer: false,
      timeout: 30_000,
      env: { TINYCLASS_API_PROXY_TARGET: "http://127.0.0.1:18080" },
    },
  ],
});
