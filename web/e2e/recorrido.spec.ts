import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"
import { gpx } from "./gpx"

// AC-3 (decisión B de Gabriel, 2026-12-16): el recorrido se lee (inicio, fin, norte, escala, kilómetros), se colorea por
// ritmo o por pulso con su leyenda, se amplía a pantalla completa con su dirección y un cursor lee kilómetro, ritmo y
// pulso. Sin mapa de fondo: no se pide nada a ningún servidor.

const pedidos: string[] = []
const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  pedidos.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  page.on("request", (r) => pedidos.push(r.url()))
  await alta(page, "2026-11-21T20:00:00")
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar", exact: true }).click()
  await page.getByRole("button", { name: "Importar actividad" }).click()
  await page.getByLabel("Archivo de actividad").setInputFiles({ name: "carrera.gpx", mimeType: "application/gpx+xml", buffer: gpx("running", "2026-11-21T07:00:00Z", 60) })
  await expect(page.getByRole("heading", { level: 1, name: "Carrera", exact: true })).toBeVisible()
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const dibujo = (page: Page) => page.getByRole("img", { name: /^Recorrido de / })

test("el recorrido lleva inicio, fin, norte, escala y marcas de kilómetro, y su resumen en texto", async ({ page }) => {
  await expect(dibujo(page)).toBeVisible()
  await expect(dibujo(page)).toHaveAccessibleName(/^Recorrido de \d+,\d\d\skm, con \d+\sm de desnivel, dibujado sin mapa\. .*una marca cada 1 kilómetro\.$/)
  const svg = dibujo(page)
  await expect(svg.locator("circle.inicio")).toHaveCount(1)
  await expect(svg.locator("circle.fin")).toHaveCount(1)
  await expect(svg.locator(".norte text")).toHaveText("N")
  await expect(svg.locator(".escala text")).toHaveText(/^\d+\s(m|km)$/)
  expect(await svg.locator(".km").count(), "una marca por kilómetro").toBeGreaterThanOrEqual(10)
  await expect(svg.locator(".km text").first()).toHaveText("1")
  // Ocupa el ancho de la columna y, como mucho, es un cuadrado
  const caja = (await svg.boundingBox())!
  const columna = (await page.locator(".track").boundingBox())!
  expect(caja.width).toBeGreaterThan(columna.width * 0.9)
  expect(caja.height).toBeLessThanOrEqual(caja.width + 40)  // + la franja de norte y escala
  // Color y leyenda: cinco tramos de ritmo, de lento a rápido; con el pulso, sus zonas
  const leyenda = page.locator(".leyenda li")
  await expect(leyenda).toHaveCount(5)
  await expect(leyenda.first()).toContainText("Más lento que")
  await expect(leyenda.last()).toContainText("Más rápido que")
  expect(await svg.locator(".trazo path").count(), "trozos por cambio de color, no un segmento por punto").toBeLessThan(40)
  await page.getByRole("button", { name: "Pulso", exact: true }).click()
  await expect(page.locator(".leyenda li").first()).toContainText(/Z\d|Menos de/)
  await expect(page.getByRole("list", { name: "Colores del recorrido por pulso" })).toBeVisible()
})

test("se amplía a pantalla completa y se cierra con «Cerrar», con el atrás y con Esc", async ({ page }) => {
  const url = page.url()
  await page.getByRole("button", { name: "Ampliar el recorrido", exact: true }).click()
  await expect(page).toHaveURL(url + "/recorrido")
  await expect(page.getByRole("heading", { level: 1, name: "Recorrido · Carrera" })).toBeVisible()
  await expect(page.getByRole("slider", { name: /^Recorrido de / })).toBeVisible()
  await page.getByRole("button", { name: "Cerrar", exact: true }).click()
  await expect(page).toHaveURL(url)
  await expect(page.getByRole("heading", { level: 1, name: "Carrera", exact: true })).toBeVisible()
  await page.getByRole("button", { name: "Ampliar el recorrido", exact: true }).click()
  await expect(page).toHaveURL(url + "/recorrido")
  await page.goBack()
  await expect(page).toHaveURL(url)
  await page.getByRole("button", { name: /^Ampliar el recorrido\. / }).click()  // tocar el dibujo también lo abre
  await expect(page).toHaveURL(url + "/recorrido")
  await expect(page).toHaveURL(url + "/recorrido")
  await page.keyboard.press("Escape")
  await expect(page).toHaveURL(url)
  // La dirección se puede abrir de golpe
  await page.goto(url + "/recorrido")
  await expect(page.getByRole("heading", { level: 1, name: "Recorrido · Carrera" })).toBeVisible()
})

test("el cursor lee kilómetro, ritmo y pulso del punto, con el teclado y con el puntero", async ({ page }) => {
  await page.goto(page.url() + "/recorrido")
  const cursor = page.getByRole("slider", { name: /^Recorrido de / })
  const lector = page.locator(".lector")
  await expect(lector).toContainText("Kilómetro–")  // sin punto elegido, guiones
  await cursor.focus()
  await page.keyboard.press("End")
  await expect(lector.locator("dd").nth(1)).toHaveText(/^\d+,\d\d\s+km$/)
  await expect(lector).toContainText("Ritmo")
  await expect(lector).toContainText(/\d+\sppm/)
  const final = await lector.textContent()
  await page.keyboard.press("Home")
  await expect(lector.locator("dd").nth(1)).toHaveText(/^0,00\s+km$/)
  expect(await lector.textContent()).not.toBe(final)
  await expect(cursor).toHaveAttribute("aria-valuetext", /^Tiempo 0:00, 0,00\skm/)
  await page.keyboard.press("ArrowRight")
  await expect(cursor).toHaveAttribute("aria-valuenow", "1")
  await expect(page.locator("circle.cursor")).toHaveCount(1)
  await page.keyboard.press("Escape")  // el primero limpia el punto; no cierra la pantalla
  await expect(page.locator("circle.cursor")).toHaveCount(0)
  await expect(page).toHaveURL(/\/recorrido$/)
  // Con el puntero: cerca del final del trazo
  const svg = cursor.locator("svg")
  const caja = (await svg.boundingBox())!
  await page.mouse.click(caja.x + caja.width / 2, caja.y + caja.height / 3)
  await expect(cursor).toHaveAttribute("aria-valuetext", /^Tiempo \d+:\d\d, \d+,\d\d\skm, \d:\d\d\s\/km, \d+\sppm/)
})

test("las gráficas comparten el cursor: pulsar una lee un punto de todas y del recorrido", async ({ page }) => {
  const grafica = page.getByRole("slider", { name: /^Pulso: entre/ })
  await grafica.click({ position: { x: 190, y: 28 } })
  await expect(page.locator(".lector dd").nth(1)).toHaveText(/^\d+,\d\d\s+km$/)
  await expect(page.locator(".cursor-linea")).toHaveCount(3)  // pulso, ritmo y altitud
  await expect(page.locator("circle.cursor")).toHaveCount(1)  // y el punto en el recorrido
  await grafica.focus()
  await page.keyboard.press("ArrowRight")
  await expect(grafica).toHaveAttribute("aria-valuetext", /^Tiempo/)
})

test("sin mapa de fondo: no se pide nada fuera de la app ni imágenes", async ({ page }) => {
  await page.goto(page.url() + "/recorrido")
  await expect(page.getByRole("slider")).toBeVisible()
  const fuera = pedidos.filter((u) => !u.startsWith("http://127.0.0.1") && !u.startsWith("http://localhost") && !u.startsWith("data:") && !u.startsWith("blob:"))
  expect(fuera, "peticiones a otros sitios").toEqual([])
  expect(pedidos.filter((u) => /\.(png|jpe?g|webp|gif)(\?|$)|tile|openstreetmap|mapbox/i.test(u)), "imágenes o teselas").toEqual([])
})

test.describe("con «reducir movimiento»", () => {
  test.use({ reducedMotion: "reduce" })
  test("abrir, mover el cursor y cerrar no animan nada", async ({ page }) => {
    await page.getByRole("button", { name: "Ampliar el recorrido", exact: true }).click()
    const cursor = page.getByRole("slider", { name: /^Recorrido de / })
    await cursor.focus()
    await page.keyboard.press("End")
    await expect(page.locator("circle.cursor")).toHaveCount(1)
    expect(await page.evaluate(() => document.getAnimations().length)).toBe(0)
    const conTransicion = await page.evaluate(() => [...document.querySelectorAll(".recorrido, .recorrido *, .lector, .lector *")]
      .filter((e) => getComputedStyle(e).transitionDuration.split(",").some((d) => parseFloat(d) > 0)).length)
    expect(conTransicion).toBe(0)
    await page.getByRole("button", { name: "Cerrar", exact: true }).click()
    expect(await page.evaluate(() => document.getAnimations().length)).toBe(0)
  })
})
