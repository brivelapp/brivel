import { mkdirSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { expect, test, type Locator, type Page } from "@playwright/test"
import { alta } from "./alta"

// La sesión de fuerza, para leerla a un metro (decisión 1 de Gabriel del 2026-12-09, opción B; R4 P-03 B dentro de la
// barra de acción de R3b C2, con las medidas de la decisión 2 del director): una cifra por fila, de num-far (64) sin
// encoger, − y + a los lados (o debajo si no caben) de target-large (56) que repiten al mantenerlos, y «Serie hecha» fija
// abajo. Revisa la regla del 2026-11-18 («las cifras grandes encogen hasta caber»). Lunes 16 de noviembre de 2026: fuerza.

const CAPTURAS = fileURLToPath(new URL("../verificacion/fuerza/", import.meta.url))
const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const weight = (page: Page) => page.getByLabel("kg", { exact: true })
const reps = (page: Page) => page.getByRole("spinbutton", { name: "repeticiones" })
const px = (l: Locator) => l.evaluate((el) => parseFloat(getComputedStyle(el).fontSize))
/** Cabe entera en la ventana, sin desplazar. */
async function inView(page: Page, l: Locator) {
  const box = (await l.boundingBox())!
  const { width, height } = page.viewportSize()!
  expect(box.y, "empieza dentro de la ventana").toBeGreaterThanOrEqual(0)
  expect(box.y + box.height, "acaba dentro de la ventana").toBeLessThanOrEqual(height + 0.5)
  expect(box.x + box.width).toBeLessThanOrEqual(width + 0.5)
}
async function atLeast(l: Locator, w: number, h: number) {
  const box = (await l.boundingBox())!
  expect(box.width, "ancho").toBeGreaterThanOrEqual(w)
  expect(box.height, "alto").toBeGreaterThanOrEqual(h)
}
/** Cuántas veces cabe el valor: el texto entero dentro de su caja, sin cortarse ni salirse. */
const fits = (l: Locator) => l.evaluate((el) => el.scrollWidth <= el.clientWidth + 1)
const noPageScrollX = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)

async function openSet(page: Page, letra = 1) {
  if (letra !== 1) await page.addInitScript((p) => {
    const poner = () => document.documentElement?.style.setProperty("font-size", p)
    poner(); document.addEventListener("DOMContentLoaded", poner)
  }, `${letra * 100}%`)
  await alta(page)
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  await expect(page.getByRole("button", { name: "Serie hecha" })).toBeVisible()
}

for (const [ancho, alto, letra] of [[390, 844, 1], [320, 640, 1], [320, 640, 2], [1280, 800, 2]] as const) {
  test(`a ${ancho}×${alto}${letra === 1 ? "" : ` con la letra al ${letra * 100} %`}: cifras de 64 sin encoger, − y + de 56 y «Serie hecha» a la vista`, async ({ page }) => {
    await page.setViewportSize({ width: ancho, height: alto })
    await openSet(page, letra)
    await weight(page).fill("102,5")  // la cifra más ancha: 5 caracteres
    for (const l of [weight(page), reps(page)]) {
      expect(await px(l), "cifra de 64 o más").toBeGreaterThanOrEqual(64)
      expect(await fits(l), "la cifra entera, sin cortarse").toBe(true)
    }
    for (const name of ["Menos peso", "Más peso", "Menos repeticiones", "Más repeticiones"]) await atLeast(page.getByRole("button", { name }), 56, 56)
    const done = page.getByRole("button", { name: "Serie hecha" })
    await inView(page, done)  // fija abajo, sin desplazar (UX-R01-015)
    await atLeast(done, 0, 56)
    expect(await noPageScrollX(page), "sin desplazamiento de lado a lado").toBe(true)
    if (letra === 1) await inView(page, page.getByRole("button", { name: "Terminar", exact: true }))  // con letra grande, la cabecera se desplaza (UX-R10i-002)
    mkdirSync(CAPTURAS, { recursive: true })
    await page.screenshot({ path: `${CAPTURAS}serie-${ancho}-letra-${letra}.png` })

    // El descanso: el reloj de 64 y −15 s, +15 s y «Saltar» de 56 en la misma barra, a la vista
    await done.click()
    const clock = page.locator(".rest-clock")
    expect(await px(clock)).toBeGreaterThanOrEqual(64)
    expect(await fits(page.locator(".rest-ring"))).toBe(true)
    for (const name of ["−15 s", "+15 s", "Saltar"]) {
      await inView(page, page.getByRole("button", { name, exact: true }))
      await atLeast(page.getByRole("button", { name, exact: true }), 56, 56)
    }
    expect(await noPageScrollX(page)).toBe(true)
    await page.screenshot({ path: `${CAPTURAS}descanso-${ancho}-letra-${letra}.png` })
    // El aviso («serie 1 apuntada», con «Deshacer») va encima de la barra, sin taparla
    const notice = (await page.locator(".notice.on").boundingBox())!
    const bar = (await page.locator(".action-bar").boundingBox())!
    expect(notice.y + notice.height, "el aviso, por encima de la barra de acción").toBeLessThanOrEqual(bar.y + 0.5)
  })
}

test("mantener pulsado − o + repite; con el teclado, flechas; un toque es un paso (R4 P-03)", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await openSet(page)
  const r0 = Number(await reps(page).getAttribute("aria-valuenow"))
  await page.getByRole("button", { name: "Más repeticiones" }).click()  // un toque: un paso, no dos
  await expect(reps(page)).toHaveAttribute("aria-valuenow", String(r0 + 1))

  // El reloj, parado: si no, corre solo mientras la prueba espera
  await page.clock.pauseAt(await page.evaluate(() => Date.now() + 1000))
  // Mantener: un paso al bajar el dedo y, tras 400 ms, uno cada 100 ms (a los 950 ms: 1 + 6)
  await page.getByRole("button", { name: "Más repeticiones" }).hover()
  await page.mouse.down()
  await page.clock.runFor(950)
  await page.mouse.up()
  await page.clock.runFor(1000)  // al soltar, para
  await expect(reps(page)).toHaveAttribute("aria-valuenow", String(r0 + 8))

  // El peso: desde vacío hasta 40 kg, manteniendo + (antes, 16 toques; UX-R01-014)
  await weight(page).fill("")
  await expect(weight(page)).toHaveAttribute("placeholder", "—")
  await expect(weight(page)).toHaveAccessibleDescription("Sin peso")
  await page.getByRole("button", { name: "Más peso" }).hover()
  await page.mouse.down()
  await page.clock.runFor(1950)  // 1 + 16 pasos de 2,5
  await page.mouse.up()
  await expect(weight(page)).toHaveValue("42,5")

  // Teclado: el control ajustable responde a las flechas, y el campo del peso también
  await reps(page).focus()
  await page.keyboard.press("ArrowDown")
  await expect(reps(page)).toHaveAttribute("aria-valuenow", String(r0 + 7))
  await weight(page).focus()
  await page.keyboard.press("ArrowUp")
  await expect(weight(page)).toHaveValue("45")
  await page.getByRole("button", { name: "Menos peso" }).focus()
  await page.keyboard.press("Enter")
  await expect(weight(page)).toHaveValue("42,5")

  // «Tipo de serie», en una fila que se abre; «Cerrar», con su nombre a la vista
  await expect(page.getByRole("group", { name: "Tipo de serie" })).toBeHidden()
  await page.locator("summary", { hasText: "Tipo de serie" }).click()
  await page.getByRole("group", { name: "Tipo de serie" }).getByRole("button", { name: "Calentamiento" }).click()
  await expect(page.locator("summary", { hasText: "Tipo de serie" })).toContainText("Calentamiento")
  await page.getByRole("button", { name: "Terminar", exact: true }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()  // vuelve adonde se abrió
})

test("con el descanso en marcha, la serie lleva su barra encima de «Serie hecha», las dos a la vista", async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 640 })
  await openSet(page)
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await page.getByRole("button", { name: "Abrir la serie 1" }).nth(1).click()  // el ejercicio siguiente, sin hacer
  const bar = page.locator(".action-bar")
  await expect(bar.getByRole("timer", { name: "Descanso" })).toBeVisible()
  await inView(page, bar.getByRole("button", { name: "Serie hecha" }))
  await inView(page, bar.getByRole("timer", { name: "Descanso" }))
})
