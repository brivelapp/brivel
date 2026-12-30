import { expect, test, type Locator, type Page } from "@playwright/test"
import { alta } from "./alta"
import { gpx } from "./gpx"

// Tanda «Actividades» (2026-12-16): lo hecho se abre desde el Calendario y desde Hoy con su propia dirección (el atrás
// vuelve de donde se salió), y lo hecho fuera del plan lleva la
// misma tarjeta que lo planificado. Sábado 21 de noviembre de 2026: el plan trae fuerza y una carrera; se importan una
// carrera de 60 min (cuenta por la del plan) y una bici por la tarde (no cuenta por ninguna: fuera del plan).

const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page, "2026-11-21T20:00:00")
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar", exact: true }).click()
  await page.getByRole("button", { name: "Importar actividad" }).click()
  await page.getByLabel("Archivo de actividad").setInputFiles([
    { name: "carrera.gpx", mimeType: "application/gpx+xml", buffer: gpx("running", "2026-11-21T07:00:00Z", 60) },
    { name: "bici.gpx", mimeType: "application/gpx+xml", buffer: gpx("cycling", "2026-11-21T17:00:00Z", 50, 6, 9) },
  ])
  await expect(page.getByRole("status")).toHaveText("2 actividades importadas")
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const urlActividad = /\/entrenar\/actividades\/own-2026-11-21T\d\d%3A\d\d%3A\d\d$/

/** Lo que se ve del detalle de una actividad con GPS: título, recorrido y vueltas. */
async function detalle(page: Page, titulo: string) {
  await expect(page.getByRole("heading", { level: 1, name: titulo, exact: true })).toBeVisible()
  await expect(page.getByRole("img", { name: "Recorrido" })).toBeVisible()
  await expect(page.getByRole("table").getByRole("row").nth(1)).toBeVisible()  // la primera vuelta
}

test("desde el Calendario, lo hecho fuera del plan se abre y el atrás vuelve al día", async ({ page }) => {
  await seccion(page, "Calendario")
  await expect(page).toHaveURL(/\/calendario$/)
  const bici = page.getByRole("region", { name: "Bici" })
  await expect(bici.getByText(/^Fuera del plan · a las \d\d:\d\d$/)).toBeVisible()
  await bici.getByRole("button", { name: "Ver la actividad: Bici" }).click()
  await expect(page).toHaveURL(urlActividad)
  await detalle(page, "Bici")
  await page.goBack()
  await expect(page).toHaveURL(/\/calendario$/)
  await expect(page.getByRole("region", { name: "Bici" })).toBeVisible()
  // La dirección se puede copiar: abierta de nuevo desde cero, es la misma pantalla
  await page.goForward()
  const url = page.url()
  await page.goto(url)
  await detalle(page, "Bici")
})

test("la carrera que cuenta por el plan también se abre desde el Calendario, con el mismo botón", async ({ page }) => {
  await seccion(page, "Calendario")
  const plan = page.locator("section.module.done", { has: page.getByText("Planificado:") })
  await plan.getByRole("button", { name: /^Ver la actividad: / }).click()
  await expect(page).toHaveURL(urlActividad)
  await detalle(page, "Carrera")
  await page.getByRole("button", { name: "Volver", exact: true }).click()
  await expect(page).toHaveURL(/\/calendario$/)
})

test("desde Hoy se abren las dos y el atrás vuelve a Hoy", async ({ page }) => {
  await seccion(page, "Hoy")
  await page.getByRole("region", { name: "Bici" }).getByRole("button", { name: "Detalles" }).click()
  await expect(page).toHaveURL(urlActividad)
  await detalle(page, "Bici")
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
  // La sesión del plan, ya hecha: sus detalles llevan a su actividad
  await page.locator("section.module.compact.done:not([aria-label^=Bici])").getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: /^Ver la actividad: / }).click()
  await detalle(page, "Carrera")
  await page.goBack()
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
})

test("la tarjeta de lo hecho fuera del plan tiene las mismas partes y el mismo tamaño que la planificada", async ({ page }) => {
  await seccion(page, "Calendario")
  const planificada = page.locator("section.module.done", { has: page.getByText("Planificado:") })
  const fuera = page.getByRole("region", { name: "Bici" })
  const partes = [".badge .icon", ".sport", ".hecha", ".big", "h2", ".target .actual", "p.muted.small-text", "button.open-activity"]
  for (const parte of partes) {
    await expect(planificada.locator(parte).first(), `planificada: ${parte}`).toBeVisible()
    await expect(fuera.locator(parte).first(), `fuera del plan: ${parte}`).toBeVisible()
  }
  // Mismo icono y mismo tamaño de título, de «Hecha» y de la cifra
  const estilo = (c: Locator, parte: string, propiedad: string) =>
    c.locator(parte).first().evaluate((e, p) => getComputedStyle(e).getPropertyValue(p), propiedad)
  for (const [parte, propiedad] of [["h2", "font-size"], [".hecha", "font-size"], [".big", "font-size"], [".badge", "width"], [".target .actual", "font-size"],
    [".sport", "font-size"]] as const) {
    expect(await estilo(fuera, parte, propiedad), `${parte} ${propiedad}`).toBe(await estilo(planificada, parte, propiedad))
  }
  expect(await fuera.evaluate((e) => getComputedStyle(e).backgroundColor)).toBe(await planificada.evaluate((e) => getComputedStyle(e).backgroundColor))
  // Lo único distinto es una palabra del subtítulo
  const subtitulo = (c: Locator) => c.locator("p.muted.small-text").first().innerText()
  expect((await subtitulo(fuera)).replace(/^Fuera del plan · /, "")).toMatch(/^a las \d\d:\d\d$/)
  expect(await subtitulo(planificada)).toMatch(/^a las \d\d:\d\d$/)
  // Misma lista de partes, en el mismo orden
  const orden = (c: Locator) => c.evaluate((e) => [...e.children].map((h) => h.tagName + "." + [...h.classList].join(".")))
  const o1 = await orden(planificada)
  const o2 = await orden(fuera)
  // Lo planificado trae además sus pasos y sus acciones («No la hice»): lo que se ve de lo hecho es igual
  const comun = (l: string[]) => l.filter((x) => !x.startsWith("P.muted") && x !== "UL.steps" && x !== "DIV.row")
  expect(comun(o2)).toEqual(comun(o1))
})
