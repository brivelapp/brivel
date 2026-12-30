import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// T8.2 (R5 §P2, opción B): a partir de 900 px, lista a la izquierda y subpantalla a la derecha en un aside, encima del
// enrutado; la fila elegida lleva aria-current. Por debajo de 900, todo sigue como antes (la subpantalla ocupa la página).

const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const fila = (page: Page, texto: string) => page.locator("button.row-button", { hasText: new RegExp(`^${texto}`) })

// [sección, fila, título del detalle, dirección]
const CASOS = [
  ["Entrenar", "Sesiones", "Sesiones", "/entrenar/sesiones"],
  ["Entrenar", "Rutinas de fuerza", "Rutinas de fuerza", "/entrenar/rutinas"],
  ["Entrenar", "Actividades", "Actividades", "/entrenar/actividades"],
  ["Entrenar", "Biblioteca de ejercicios", "Biblioteca de ejercicios", "/entrenar/biblioteca"],
  ["Perfil", "Tu semana", "Tu semana", "/perfil/semana"],
  ["Perfil", "Objetivo", "Objetivo", "/perfil/objetivo"],
  ["Perfil", "Zapatillas y bicis", "Zapatillas y bicis", "/perfil/material"],
  ["Progreso", "Tus medidas", "Tus medidas", "/progreso/medidas"],
] as const

for (const ancho of [900, 1280]) {
  test.describe(`${ancho} px`, () => {
    test.use({ viewport: { width: ancho, height: 900 } })
    test.beforeEach(async ({ page }) => { await alta(page) })

    for (const [sec, nombre, titulo, ruta] of CASOS) {
      test(`${sec} → ${nombre}: lista y detalle a la vez`, async ({ page }) => {
        await seccion(page, sec)
        await fila(page, nombre).click()
        await expect(page).toHaveURL(new RegExp(`${ruta}$`))
        const aside = page.getByRole("complementary", { name: titulo, exact: true })
        await expect(aside.getByRole("heading", { level: 2, name: titulo, exact: true })).toBeVisible()
        await expect(fila(page, nombre)).toBeVisible()  // la lista sigue a la vista
        await expect(fila(page, nombre)).toHaveAttribute("aria-current", "page")
        await expect(page.locator("button.row-button[aria-current]")).toHaveCount(1)
        const l = (await fila(page, nombre).boundingBox())!, d = (await aside.boundingBox())!
        expect(l.x + l.width, "el detalle va a la derecha de la lista").toBeLessThanOrEqual(d.x)
        expect(l.width, "la lista mide 380").toBeLessThanOrEqual(380)
        // El atrás del navegador cierra el detalle, sin estado aparte
        await page.goBack()
        await expect(aside).toHaveCount(0)
        await expect(page.locator("button.row-button[aria-current]")).toHaveCount(0)
      })
    }

    test("Ajustes: lista y detalle a la vez, y la fila elegida con aria-current", async ({ page }) => {
      await seccion(page, "Perfil")
      await page.getByRole("button", { name: "Ajustes" }).click()
      await page.locator("button.settings-row", { hasText: "Aviso de salud" }).click()
      await expect(page).toHaveURL(/\/perfil\/ajustes\/aviso-de-salud$/)
      await expect(page.getByRole("complementary", { name: "Aviso de salud" })).toBeVisible()
      await expect(page.locator("button.settings-row", { hasText: "Aviso de salud" })).toHaveAttribute("aria-current", "page")
      await expect(page.locator("button.settings-row[aria-current]")).toHaveCount(1)
    })

    test("Progreso: los 4 widgets en una fila", async ({ page }) => {
      await seccion(page, "Progreso")
      const tops = await page.locator(".widgets .widget").evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().top)))
      expect(tops.length).toBeGreaterThan(0)
      expect(new Set(tops).size, `alturas: ${tops}`).toBe(1)
    })

    test("la subpantalla da el título de la pestaña", async ({ page }) => {
      await seccion(page, "Entrenar")
      await fila(page, "Sesiones").click()
      await expect(page).toHaveTitle("Sesiones · Brivel")
    })

    test("sin subpantalla, el aside invita a elegir una fila", async ({ page }) => {
      await seccion(page, "Entrenar")
      await expect(page.getByRole("complementary", { name: "Detalle" })).toContainText("Elige una fila")
    })
  })
}

test.describe("por debajo de 900 px nada cambia", () => {
  test.use({ viewport: { width: 899, height: 900 } })
  test.beforeEach(async ({ page }) => { await alta(page) })

  for (const [sec, nombre, titulo, ruta] of CASOS) {
    test(`${sec} → ${nombre}: la subpantalla ocupa la página`, async ({ page }) => {
      await seccion(page, sec)
      await fila(page, nombre).click()
      await expect(page).toHaveURL(new RegExp(`${ruta}$`))
      await expect(page.getByRole("heading", { level: 1, name: titulo, exact: true })).toBeVisible()
      await expect(page.getByRole("complementary")).toHaveCount(0)
      await expect(page.locator("button.row-button")).toHaveCount(0)  // sin lista a la vista
    })
  }

  test("Progreso: los widgets siguen de dos en dos", async ({ page }) => {
    await seccion(page, "Progreso")
    const tops = await page.locator(".widgets .widget").evaluateAll((els) => els.map((e) => Math.round(e.getBoundingClientRect().top)))
    expect(new Set(tops).size).toBeGreaterThan(1)
  })
})

// La semana del Calendario usaba la misma clase que esta tabla y le quitó las columnas (2026-12-30)
test("Tu semana: los − y los + van en columna, midan lo que midan los nombres de los días", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 800 })
  await alta(page)
  await page.goto("/perfil/semana")
  const filas = page.locator(".week-row")
  await expect(filas).toHaveCount(7)
  const xs = (n: number) => filas.evaluateAll((els, n) => [...new Set(els.map((e) => Math.round(e.querySelectorAll("button")[n].getBoundingClientRect().left)))], n)
  expect(await xs(0)).toHaveLength(1)
  expect(await xs(1)).toHaveLength(1)
})
