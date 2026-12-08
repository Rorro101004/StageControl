import { expect, test } from "@playwright/test";

test.describe("StageControl Frontend E2E (Hito 2)", () => {
  test("1. Renderizado visual y estilos Tactile Street Broadcast en Home", async ({ page }) => {
    await page.goto("/");

    await expect(page.getByText("EN VIVO AHORA")).toBeVisible();
    await expect(page.getByText("TORNEOS DE LA ORGANIZACIÓN")).toBeVisible();
    await expect(page.getByText("UPSET ALERTS (ACTIVIDAD RECIENTE)")).toBeVisible();

    const bodyBg = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
    expect(bodyBg).toBe("rgb(246, 245, 241)"); // #F6F5F1

    const hazardBar = page.locator(".hazard-bar").first();
    await expect(hazardBar).toBeVisible();

    const heroCard = page.locator(".hud-chamfer").first();
    const borderColor = await heroCard.evaluate((el) => getComputedStyle(el).borderColor);
    const boxShadow = await heroCard.evaluate((el) => getComputedStyle(el).boxShadow);
    expect(borderColor).toBe("rgb(20, 20, 19)"); // #141413
    expect(boxShadow).toContain("rgb(20, 20, 19)");
  });

  test("2. Navegación completa entre Home, Bracket, Analítica, Jugadores y Ficha", async ({ page }) => {
    await page.goto("/");

    await page.getByRole("link", { name: /ENTRAR AL BRACKET EN VIVO/i }).click();
    await expect(page).toHaveURL(/\/tournaments\/[0-9a-f-]+/i);
    await expect(page.getByText("WINNERS BRACKET & GRAND FINALS")).toBeVisible();

    await page.getByRole("link", { name: "Analítica" }).click();
    await expect(page).toHaveURL(/\/analytics$/);
    await expect(page.getByText("HEATMAP DE MATCHUPS")).toBeVisible();
    await expect(page.getByText("LEADERBOARD GLOBAL ELO")).toBeVisible();

    await page.getByRole("link", { name: "Jugadores" }).click();
    await expect(page).toHaveURL(/\/players$/);
    await expect(page.getByText("DIRECTORIO DE JUGADORES")).toBeVisible();

    await page.locator('a[href^="/players/"]').first().click();
    await expect(page).toHaveURL(/\/players\/[0-9a-f-]+/i);
    await expect(page.getByText("EVOLUCIÓN ELO")).toBeVisible();
  });

  test("3. Interactividad del Bracket: Highlight Player y apertura del Sheet de Set Details", async ({ page }) => {
    await page.goto("/");
    await page.getByRole("link", { name: /ENTRAR AL BRACKET EN VIVO/i }).click();

    const nodes = page.locator('[data-testid^="set-node-"]');
    await expect(nodes.first()).toBeVisible();

    const searchInput = page.getByPlaceholder("Highlight Player...");
    await searchInput.fill("SC_Admin");

    await expect(page.locator('[data-testid^="set-node-"].opacity-35').first()).toBeVisible();
    await expect(page.locator('[data-testid^="set-node-"]:not(.opacity-35)').first()).toBeVisible();

    await searchInput.fill("");
    await nodes.first().click();

    const sheet = page.getByTestId("set-details-sheet");
    await expect(sheet).toBeVisible();
    await expect(sheet.getByText(/SET DETAILS/i)).toBeVisible();
  });

  test("4. Interacción del Heatmap: cambio de juego y tooltip de matchup al hacer hover", async ({ page }) => {
    await page.goto("/analytics");

    await expect(page.getByRole("heading", { name: /STREET FIGHTER 6/i })).toBeVisible();
    const firstCell = page.locator('td[data-testid^="cell-"]').first();
    await expect(firstCell).toBeVisible();
    await firstCell.hover();

    const tooltip = page.getByTestId("matchup-tooltip");
    await expect(tooltip).toBeVisible();
    await expect(tooltip).toContainText("vs");

    await page.getByRole("button", { name: /ULTRA STREET FIGHTER IV/i }).click();
    await expect(page.getByRole("heading", { name: /ULTRA STREET FIGHTER IV/i })).toBeVisible();
  });

  test("5. Autenticación demo STAFF y apertura del modal de reporte en set READY", async ({ page }) => {
    await page.goto("/login");

    await page.getByRole("button", { name: /STAFF/i }).click();
    await expect(page).toHaveURL(/\/me$/);
    await expect(page.getByRole("heading", { name: "IberiaStaff" })).toBeVisible();

    await page.getByRole("link", { name: /LIVE:/i }).click();
    await expect(page).toHaveURL(/\/tournaments\/[0-9a-f-]+/i);

    const readyNode = page.locator('[data-set-status="READY"]').first();
    await expect(readyNode).toBeVisible();
    await readyNode.click();

    const sheet = page.getByTestId("set-details-sheet");
    await expect(sheet).toBeVisible();

    const reportBtn = sheet.getByRole("button", { name: /REPORTAR RESULTADO/i });
    await expect(reportBtn).toBeVisible();
    await reportBtn.click();

    await expect(page.getByRole("heading", { name: /REPORTAR RESULTADO/i })).toBeVisible();
    await expect(page.getByLabel("Game 1 P1 Personaje")).toBeVisible();
    await expect(page.getByLabel("Game 1 P2 Personaje")).toBeVisible();
    await expect(page.getByRole("button", { name: /CONFIRMAR MARCADOR/i })).toBeVisible();
  });

  test("6. Indicador SSE LIVE conectado en tiempo real en verde", async ({ page }) => {
    await page.goto("/");
    await page.getByRole("link", { name: /ENTRAR AL BRACKET EN VIVO/i }).click();

    const sseBadge = page.getByTestId("sse-status");
    await expect(sseBadge).toBeVisible();
    await expect(sseBadge).toHaveAttribute("data-sse-state", "CONNECTED");
    await expect(sseBadge).toContainText("SSE LIVE · CONECTADO");
  });
});
