import { expect, test } from "@playwright/test";
import type { Page } from "@playwright/test";

async function interruptChunk(page: Page, chunk: RegExp, browserName: string) {
  await page.route(chunk, async (route) => {
    if (browserName !== "webkit") {
      await route.fulfill({ status: 503, headers: { "Cache-Control": "no-store" } });
      return;
    }
    // WebKit retains the intercepted HTTP failure after reload. Reject the module's first evaluation instead.
    const response = await route.fetch();
    const script = await response.text();
    await route.fulfill({
      response,
      body: `if (!sessionStorage.getItem("tinyclass:test-module-rejected")) {
        sessionStorage.setItem("tinyclass:test-module-rejected", "true");
        throw new Error("Simulated page load failure");
      }
      ${script}`,
    });
  }, { times: 1 });
}

export function registerResilienceFlows(email: string, password: string) {
  test("lỗi tải màn hình giữ menu, đổi trang và tải lại khôi phục được", async ({
    page,
    browserName,
  }) => {
    await page.goto("/login");
    await page.getByLabel("Địa chỉ email").fill(email);
    await page.getByLabel("Mật khẩu", { exact: true }).fill(password);
    await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
    await expect(page).toHaveURL(/\/teacher$/);
    const navigation = page.getByRole("navigation", { name: "Điều hướng chính" });

    await interruptChunk(page, /\/assets\/NotificationPage-[^/]+\.js(?:\?.*)?$/, browserName);
    await navigation.getByRole("link", { name: "Cập nhật của bạn", exact: true }).click();
    await expect(page.getByRole("alert")).toContainText("Không thể mở trang này");
    await expect(navigation).toBeVisible();
    await page.screenshot({ path: "test-results/ui-page-error-desktop.png", fullPage: true });

    await navigation.getByRole("link", { name: "Tổng quan", exact: true }).click();
    await expect(page.getByRole("heading", { name: /^Xin chào,/ })).toBeVisible();
    await expect(page.getByText("Không thể mở trang này")).toHaveCount(0);

    await navigation.getByRole("link", { name: "Cập nhật của bạn", exact: true }).click();
    // React.lazy caches a rejected import for this document; a reload starts a fresh one.
    await page.getByRole("button", { name: "Tải lại trang", exact: true }).click();
    await expect(page.getByRole("heading", { name: "Cập nhật của bạn", exact: true })).toBeVisible();
    await expect(navigation).toBeVisible();
  });

  test("màn hình công khai báo lỗi tải trang và có thể tải lại", async ({ page, browserName }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await interruptChunk(page, /\/assets\/PasswordPages-[^/]+\.js(?:\?.*)?$/, browserName);
    await page.goto("/forgot-password");
    await expect(page.getByRole("alert")).toContainText("Không thể mở trang này");
    await page.screenshot({ path: "test-results/ui-page-error-mobile.png", fullPage: true });
    await page.getByRole("button", { name: "Tải lại trang", exact: true }).click();
    await expect(page.getByLabel("Địa chỉ email")).toBeVisible();
    await expect(page.getByText("Không thể mở trang này")).toHaveCount(0);
  });
}
