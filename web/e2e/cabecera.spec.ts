import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// T7.4 (R5 §P1, opción B, «título primero»): el título de 26 siempre en el mismo sitio, el subtítulo debajo, la acción de la
// pestaña a la derecha en 44 × 44 y la subpantalla con el mismo título y un chevron SVG dentro de 44.

test.use({ viewport: { width: 390, height: 844 } })
test.beforeEach(async ({ page }) => { await alta(page) })

const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const caja = async (page: Page, selector: string) => (await page.locator(selector).first().boundingBox())!

test("el título de la pestaña está a la misma altura en todas", async ({ page }) => {
  const tops: Record<string, number> = {}
  for (const [nombre, h1] of [["Hoy", "main > header h1"], ["Calendario", "main h1"], ["Entrenar", "main > header h1"], ["Progreso", "main > header h1"], ["Perfil", "main > header h1"]] as const) {
    await seccion(page, nombre)
    await expect(page.locator(h1).first()).toBeVisible()
    const b = await caja(page, h1)
    tops[nombre] = Math.round(b.y * 10) / 10
    expect(b.height, `${nombre}: el título mide 44 de alto`).toBe(44)
  }
  expect(new Set(Object.values(tops)).size, `alturas del título por pestaña: ${JSON.stringify(tops)}`).toBe(1)
})

test("el subtítulo va debajo del título y la acción de Perfil, a su derecha en 44 × 44", async ({ page }) => {
  for (const [nombre, sub] of [["Entrenar", "Por tu cuenta"], ["Progreso", "Últimos 90 días"]] as const) {
    await seccion(page, nombre)
    const t = await caja(page, "main > header h1")
    const s = (await page.getByText(sub, { exact: true }).first().boundingBox())!
    expect(s.y, `${nombre}: «${sub}» debajo del título`).toBeGreaterThanOrEqual(t.y + t.height - 1)
  }
  await seccion(page, "Perfil")
  const t = await caja(page, "main > header h1")
  const a = (await page.getByRole("button", { name: "Ajustes" }).boundingBox())!
  expect(a.width).toBe(44); expect(a.height).toBe(44)
  expect(a.x).toBeGreaterThan(t.x + 20)
  expect(Math.abs(a.y - t.y)).toBeLessThan(1)
})

test("la subpantalla tiene el mismo título de 26 y un chevron SVG dentro de 44", async ({ page }) => {
  await seccion(page, "Entrenar")
  const tab = await page.locator("main > header h1").evaluate((e) => getComputedStyle(e).fontSize)
  await page.locator("button.row-button", { hasText: /^Sesiones/ }).click()
  const sub = await page.getByRole("heading", { level: 1, name: "Sesiones" }).evaluate((e) => getComputedStyle(e).fontSize)
  expect(sub).toBe(tab)
  const volver = page.getByRole("button", { name: "Volver a Entrenar" })
  const b = (await volver.boundingBox())!
  expect(b.width).toBe(44); expect(b.height).toBe(44)
  expect(await volver.locator("span.icon").count(), "un SVG, no un carácter").toBe(1)
  expect(await volver.innerText()).toBe("")
})
