import { expect, type Page } from "@playwright/test";

export const e2eConsent = {
  noticeVersion: "2026-11-26.1",
  representativeConsented: true,
  birthDate: "2022-04-08",
  childConfirmed: true,
  photosAllowed: true,
  videosAllowed: true,
};

export async function acceptWithConsent(page: Page) {
  const representative = page.getByLabel(/Tôi là người đại diện theo pháp luật/);
  await expect(representative).toBeVisible();
  const birthday = page.getByLabel("Xác nhận ngày sinh của bé");
  if (await birthday.isVisible()) await birthday.fill(e2eConsent.birthDate);
  const child = page.getByLabel("Bé đã được giải thích, đã hiểu và đồng ý.");
  if (await child.isVisible()) await child.check();
  await representative.check();
  await page.getByLabel(/Tôi đồng ý dùng ảnh/).check();
  await page.getByLabel(/Tôi đồng ý dùng video/).check();
  await page.getByRole("button", { name: "Nhận lời mời", exact: true }).click();
}
