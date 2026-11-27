import type { Page } from "@playwright/test";

export function collectPageErrors(page: Page, errors: string[]) {
  const windowsWebKit = process.platform === "win32" && page.context().browser()?.browserType().name() === "webkit";
  page.on("pageerror", error => {
    // Windows WebKit can report canceled localhost API requests as page errors during navigation.
    if (windowsWebKit && /^\/127\.0\.0\.1:\d+\/api\/v1\/\S+ due to access control checks\.$/.test(error.message)) return;
    errors.push(error.message);
  });
}
