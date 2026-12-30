import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"
import { gpx } from "./gpx"

// AC-2 (decisiones A, C y D de Gabriel, 2026-12-16): el detalle de una actividad tiene un orden, se borra con «Deshacer»
// sin diálogos del navegador, empieza por su título, cabe a 320 px con la letra al 200 % y el recorrido se lee con palabras.

const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  page.on("dialog", (d) => { errors.push(`diálogo del navegador: ${d.message()}`); d.dismiss() })  // nada de confirm()
  await alta(page, "2026-11-21T20:00:00")
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar", exact: true }).click()
  await page.getByRole("button", { name: "Importar actividad" }).click()
  await page.getByLabel("Archivo de actividad").setInputFiles({ name: "carrera.gpx", mimeType: "application/gpx+xml", buffer: gpx("running", "2026-11-21T07:00:00Z", 40) })
  await expect(page.getByRole("heading", { level: 1, name: "Carrera", exact: true })).toBeVisible()  // con uno solo se abre
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const aviso = (page: Page) => page.locator(".notice")

test("el orden es cifras, vueltas, zonas, gráficas, recorrido y mejores marcas", async ({ page }) => {
  const y = async (l: ReturnType<Page["locator"]>) => (await l.first().boundingBox())!.y
  const bloques = {
    cifras: page.locator(".stats"),
    vueltas: page.getByRole("table", { name: "Vueltas" }),
    zonas: page.getByRole("heading", { name: "Tiempo en cada zona de pulso" }),
    graficas: page.locator(".chart"),
    recorrido: page.locator(".track"),
    marcas: page.getByRole("heading", { name: /de esta actividad, por duración$/ }),
  }
  const ys: number[] = []
  for (const [nombre, l] of Object.entries(bloques)) { await expect(l.first(), nombre).toBeVisible(); ys.push(await y(l)) }
  expect(ys, Object.keys(bloques).join(" < ")).toEqual([...ys].sort((a, b) => a - b))
  // Lo que el detalle dice de sí mismo: de pulso, y de esta actividad (no un récord de siempre)
  await expect(page.getByText("Tu mejor media en cada duración")).toHaveCount(0)
  await expect(page.locator(".zone-row").first()).toContainText(/Respiras|Ritmo de charla|Notas el esfuerzo|Duro|Casi al límite/)
})

test("borrar no pregunta: avisa de todo lo que se lleva, se puede deshacer y vuelve con sus gráficas", async ({ page }) => {
  await page.getByRole("button", { name: "Borrar la actividad" }).click()
  await expect(page).toHaveURL(/\/entrenar\/actividades$/)
  await expect(page.getByRole("status")).toHaveText(/^Actividad borrada: ya no cuenta en tu plan ni en Progreso/)
  await expect(page.getByRole("button", { name: /^Carrera/ })).toHaveCount(0)
  await aviso(page).getByRole("button", { name: "Deshacer" }).click()
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await page.getByRole("button", { name: /^Carrera/ }).click()
  await expect(page.locator(".chart").first()).toBeVisible()  // las series, que viven fuera de los datos, también vuelven
  await expect(page.locator(".track")).toBeVisible()
})

test("el botón de borrar mide lo que se pulsa aunque la ventana sea baja", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 500 })
  const borrar = page.getByRole("button", { name: "Borrar la actividad" })
  await borrar.scrollIntoViewIfNeeded()
  expect((await borrar.boundingBox())!.height).toBeGreaterThanOrEqual(44)
})

test("al abrir, el foco empieza por el título", async ({ page }) => {
  await page.getByRole("button", { name: "Volver", exact: true }).click()
  await page.getByRole("button", { name: /^Carrera/ }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Carrera", exact: true })).toBeFocused()
})

test("las vueltas caben a 320 px con la letra al 200 % y no parten las palabras", async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 700 })
  await page.evaluate(() => document.documentElement.style.setProperty("font-size", "200%"))
  const tabla = page.getByRole("table", { name: "Vueltas" })
  await expect(tabla).toBeVisible()
  const ancho = await page.evaluate(() => [document.documentElement.scrollWidth, document.documentElement.clientWidth])
  expect(ancho[0], "sin desplazamiento horizontal").toBeLessThanOrEqual(ancho[1])
  const t = (await tabla.boundingBox())!
  expect(t.x + t.width).toBeLessThanOrEqual(320)
  // «Distancia» o «Vuelta» no se parten letra a letra: ninguna celda es más estrecha que su palabra más larga
  const partida = await page.evaluate(() => [...document.querySelectorAll<HTMLElement>(".vueltas td")]
    .some((td) => td.scrollWidth > td.clientWidth + 1))
  expect(partida).toBe(false)
  // El lector sigue oyendo tabla, filas y celdas con su cabecera
  await expect(tabla.getByRole("row").nth(1)).toHaveAccessibleName(/^Vuelta 1: /)
  await expect(tabla.getByRole("columnheader", { name: "Distancia" })).toHaveCount(1)
})

test("el recorrido se lee con palabras, y los números no parten su unidad", async ({ page }) => {
  await expect(page.locator(".track").getByRole("img", { name: /^Recorrido de \d+,\d\d\skm, con \d+\sm de desnivel, dibujado sin mapa\./ })).toBeVisible()
  const texto = await page.locator("main").innerText()
  expect(texto, "una unidad con espacio normal se parte al final de la línea").not.toMatch(/\d [/]?(km|ppm|W|m)\b/)
  await expect(page.getByText(/Grabada con este móvil/)).toHaveCount(0)
})
