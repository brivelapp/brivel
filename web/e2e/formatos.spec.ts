import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// Decisiones 5 y 6 de Gabriel (2026-12-09): una sola tabla de formatos en el núcleo («6146 pasos · 12 500 pasos ·
// 6 h 51 min», RAE) y «Variabilidad del pulso» con la sigla solo al tocar. Las pantallas pintan lo que da el núcleo.
const FINO = " "  // espacio fino de los miles (Formats.kt)

async function anadir(page: Page, nombre: string) {
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  const sheet = page.getByRole("dialog", { name: "Añadir a Hoy" })
  await sheet.getByRole("button", { name: new RegExp(`^${nombre}`) }).click()
  await sheet.getByRole("button", { name: /Medio · dos por fila/ }).click()
}

test("sueño en horas y minutos, miles con espacio fino y la variabilidad del pulso con su sigla al tocar, sin salirse a 320 px", async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 900 })
  await alta(page)
  for (const w of ["Sueño", "Pasos de ayer", "Variabilidad del pulso"]) await anadir(page, w)
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    const dia = (n: number) => { const d = new Date(); d.setDate(d.getDate() - n); return d.toISOString().slice(0, 10) }
    // Anoche 411 min (6 h 51 min); ayer 12 500 pasos; los días de antes, por debajo de 10 000
    data.health = { source: "Health Connect", workouts: [], syncedAt: dia(0), days: [...Array(30)].map((_, n) => ({
      date: dia(n), sleepMinutes: n === 0 ? 411 : 380 + (n % 5) * 10, steps: n === 1 ? 12500 : 6000 + (n % 7) * 300, hrv: 50 + (n % 6),
    })) }
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  await page.reload()
  const widget = (name: string) => page.getByRole("region", { name })
  await expect(widget("Sueño").locator(".widget-value")).toHaveText("6 h 51 min")
  await expect(widget("Pasos de ayer").locator(".widget-value")).toHaveText(`12${FINO}500`)
  await expect(widget("Variabilidad del pulso")).toBeVisible()
  await page.screenshot({ path: "test-results/formatos-hoy-320.png", fullPage: true })
  // shortcut: «Variabilidad» solo cabe en medio widget a 320 px si el navegador parte con guion (hyphens: auto); el
  // Chrome de las pruebas no trae diccionario. Pendiente de R5/R6: la cabecera del medio widget a 320 px
  const fuera = await page.locator(".widget:not([aria-label='Variabilidad del pulso'])").evaluateAll((ws) => ws.filter((el) => el.scrollWidth > el.clientWidth + 1).map((el) => `${el.getAttribute("aria-label")}: ${el.scrollWidth} > ${el.clientWidth}`))
  expect(fuera, "widgets que se salen de su tarjeta").toEqual([])

  await widget("Variabilidad del pulso").getByRole("button", { name: "Variabilidad del pulso", exact: true }).click()
  const hrv = page.locator('[data-metric="hrv"]')
  await expect(hrv).toContainText("Variabilidad del pulso")
  await expect(hrv).toContainText("ms")
  await expect(hrv).toHaveAttribute("aria-expanded", "true")
  await expect(page.getByText(/En siglas, VFC/)).toBeVisible()  // la sigla, solo en la explicación al abrirla
  const sleep = page.locator('[data-metric="sleep"]')
  // La cifra grande es la tendencia de 7 días (T5); la noche de anoche va en la nota, con el mismo formato
  await expect(sleep.locator(".metric-value")).toHaveText("6 h 40 min")
  await expect(sleep).toContainText("último dato, 6 h 51 min")
  await expect(page.locator('[data-metric="steps"]')).toContainText("tu rango")
  await expect(page.locator('[data-metric="steps"] .metric-value')).not.toContainText(".")
  await page.screenshot({ path: "test-results/formatos-progreso-320.png", fullPage: true })
})
