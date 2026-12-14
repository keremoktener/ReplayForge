import { test, expect } from "@playwright/test";
test("inspect a duplicate charge and verify replay", async ({ page }) => {
  const button = (name: string) =>
    page.getByRole("button", { name, exact: true });
  await page.goto("/");
  await button("Step").click();
  await expect(page.getByText("Paused", { exact: true })).toBeVisible();
  await button("Resume").click();
  await button("Pause").click();
  await page.getByLabel("Playback speed").selectOption("40");
  await button("Resume").click();
  await expect(page.getByText("Complete", { exact: true })).toBeVisible();
  await page.locator("nav").getByText("Timeline").click();
  await page.getByLabel("Failure", { exact: true }).selectOption("Invariant");
  await page.locator(".entry").first().click();
  await expect(page.getByText(/Charged 9800/)).toBeVisible();
  await button("Replay").click();
  await button("Verify replay").click();
  await expect(
    page.getByText("Matched all 29 recorded operations"),
  ).toBeVisible();
  await button("Workspace").click();
  await button("Reset").click();
  await expect(page.getByText("Ready", { exact: true }).first()).toBeVisible();
  await expect(button("Start")).toBeEnabled();
});
test("save and reload an injected failure", async ({ page }) => {
  await page.goto("/");
  await page.getByText("Edit scenario").click();
  await page.getByLabel("Name", { exact: true }).fill("Browser test");
  await page
    .getByRole("combobox", { name: "Fault", exact: true })
    .selectOption("CRASH_BEFORE");
  await page.getByText("Save scenario").click();
  await expect(
    page.getByRole("button", { name: "Saved", exact: true }),
  ).toBeVisible();
  await page
    .getByLabel("Load scenario")
    .selectOption({ label: "Saved · Browser test" });
  await expect(
    page.getByRole("combobox", { name: "Fault", exact: true }),
  ).toHaveValue("CRASH_BEFORE");
});
