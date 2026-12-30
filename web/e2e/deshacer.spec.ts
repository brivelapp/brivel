import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// UX T2 (decisión 1 del director del 2026-12-05, R4 P-01/P-02, R3a P6): un solo aviso (web/src/Notice.tsx) que dura 10 s
// con «Deshacer» y 4 s sin acción, no se va con el foco o el puntero dentro, lo lee el lector de pantalla y cada acción
// reversible tiene además un camino fijo. Lunes 16 de noviembre de 2026 (alta.ts): hoy toca fuerza.

const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page)
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const notice = (page: Page) => page.locator(".notice")
const undo = (page: Page) => notice(page).getByRole("button", { name: "Deshacer" })
const fuerza = (page: Page) => page.getByRole("region", { name: "Fuerza" })
// «La he hecho» es del cardio; la fuerza lleva «Ya la he hecho» (entrenar.spec.ts). El sábado 21 toca rodaje
const rodaje = (page: Page) => page.getByRole("region", { name: "Rodaje suave" })
const sabado = async (page: Page) => { await page.clock.setSystemTime(new Date("2026-11-21T10:00:00")); await page.goto("/hoy"); await expect(rodaje(page)).toBeVisible() }

test("«La he hecho» se deshace en el aviso y, sin prisa, con «No la hice» en Detalles", async ({ page }) => {
  await sabado(page)
  await expect(page.getByRole("status")).toHaveText("")  // la región ya está antes: así el lector oye lo que entra
  const done = rodaje(page).getByRole("button", { name: "La he hecho" })
  await done.focus()
  await page.keyboard.press("Enter")
  await expect(page.getByRole("status")).toHaveText("Carrera: hecha")
  await expect(rodaje(page).getByText("Hecha")).toBeVisible()
  // El botón pulsado ya no está: el foco pasa al siguiente de la tarjeta, no al principio de la página (R4 P-08)
  await expect(rodaje(page).getByRole("button", { name: "Detalles" })).toBeFocused()

  await undo(page).click()
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await expect(undo(page)).toHaveCount(0)
  await expect(done).toBeVisible()
  await expect(rodaje(page).getByText("Hecha")).toHaveCount(0)
  await expect(rodaje(page).getByRole("button", { name: "Detalles" })).toBeFocused()

  // El camino fijo, sin límite de tiempo
  await done.click()
  await page.clock.runFor(11_000)
  await expect(notice(page)).not.toHaveClass(/on/)
  await rodaje(page).getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: "No la hice" }).click()
  await expect(page.getByRole("status")).toHaveText("Carrera: pendiente")
  await expect(page.getByRole("button", { name: "La he hecho" })).toBeVisible()
  await expect(page.getByRole("button", { name: "No la hice" })).toHaveCount(0)
})

test("«Hoy no puedo entrenar» dice adónde pasa la sesión y se deshace", async ({ page }) => {
  await fuerza(page).getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: "Hoy no puedo entrenar" }).click()
  await expect(page.getByRole("status")).toHaveText(/^Hoy no entrenas\. La fuerza (pasa al \p{L}+|no cabe en lo que queda de semana)$/u)
  await expect(fuerza(page)).toHaveCount(0)
  await undo(page).click()
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await expect(page.getByRole("button", { name: "Hoy no puedo entrenar" })).toBeVisible()
  await expect(page.getByText("Sentadilla copa").first()).toBeVisible()
})

test("mover la sesión a otro día se deshace y vuelve a hoy", async ({ page }) => {
  await fuerza(page).getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: "Moverla a otro día" }).click()
  await page.getByRole("dialog", { name: "Mover «Fuerza»" }).getByRole("button", { name: /^Mover aquí/ }).first().click()  // la hoja (T3)
  await expect(page.getByRole("status")).toHaveText(/^Fuerza: movida al \p{L}+$/u)
  await expect(fuerza(page)).toHaveCount(0)
  await undo(page).click()
  await expect(page.getByRole("button", { name: "Moverla a otro día" })).toBeVisible()
  await expect(page.getByText(/La has movido aquí/)).toHaveCount(0)
})

test("quitar un widget se deshace: vuelve a su sitio y con su tamaño", async ({ page }) => {
  for (const name of ["Variabilidad del pulso", "Sueño"]) {
    await page.getByRole("button", { name: "Añadir a Hoy" }).click()
    const sheet = page.getByRole("dialog", { name: "Añadir a Hoy" })
    await sheet.getByRole("button", { name: new RegExp(`^${name}`) }).click()
    await sheet.getByRole("button", { name: /Medio · dos por fila/ }).click()
  }
  const order = ["Esta semana", "Variabilidad del pulso", "Sueño"]
  await expect(page.locator(".widget h3")).toHaveText(order)
  await page.getByRole("button", { name: "Opciones de Variabilidad del pulso" }).click()
  await page.getByRole("menuitem", { name: "Quitar de Hoy" }).click()
  await expect(page.getByRole("status")).toHaveText("Variabilidad del pulso: quitado de Hoy")
  // el widget siguiente: su título, que abre su sitio (T3, R3a P2)
  await expect(page.getByRole("region", { name: "Sueño" }).getByRole("button", { name: "Sueño", exact: true })).toBeFocused()
  await undo(page).click()
  await expect(page.locator(".widget h3")).toHaveText(order)  // no al final
  await expect(page.getByRole("region", { name: "Variabilidad del pulso" })).not.toHaveClass(/wide/)
})

test("en la fuerza sin rutina, quitar un ejercicio sin series se deshace; con series se pregunta y no hay «Deshacer»", async ({ page }) => {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: "Entrenar sin rutina" }).click()
  for (const name of ["Sentadilla con barra", "Remo con mancuerna"]) {
    await page.getByRole("button", { name: "Añadir ejercicio" }).click()
    const picker = page.getByRole("dialog", { name: "Añadir ejercicio" })
    await picker.getByLabel("Buscar").fill(name)
    await picker.getByRole("button", { name: new RegExp(`^${name} [A-ZÁÉÍÓÚ]`) }).click()
  }
  await page.getByRole("button", { name: "Serie hecha" }).click()  // una serie de sentadilla
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()

  const pregunta = page.getByRole("dialog", { name: /^¿Quitar / })
  await page.getByRole("button", { name: "Quitar Remo con mancuerna" }).click()
  await expect(page.getByRole("status")).toHaveText("Remo con mancuerna: quitado del entreno")
  await expect(pregunta).toHaveCount(0)  // lo reversible se deshace, no se pregunta
  await undo(page).click()
  await expect(page.getByRole("button", { name: "Quitar Remo con mancuerna" })).toBeVisible()

  await page.getByRole("button", { name: "Quitar Sentadilla con barra" }).click()
  await pregunta.getByRole("button", { name: "Quitar" }).click()  // con series apuntadas, se pregunta antes
  await expect(page.getByRole("status")).toHaveText("Ejercicio quitado")
  await expect(undo(page)).toHaveCount(0)
})

test("accesible: 10 s con acción y 4 s sin ella, y no se va con el foco o el puntero dentro", async ({ page }) => {
  await sabado(page)
  await rodaje(page).getByRole("button", { name: "La he hecho" }).click()
  await expect(notice(page)).toHaveClass(/on/)
  await page.clock.runFor(9_000)
  await expect(undo(page)).toBeVisible()
  await page.clock.runFor(2_000)
  await expect(notice(page)).not.toHaveClass(/on/)
  await expect(page.getByRole("status")).toHaveText("")

  // Con el foco dentro no se va; al salir, vuelve a contar los 10 s enteros
  await rodaje(page).getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: "No la hice" }).click()
  await undo(page).focus()
  await page.clock.runFor(60_000)
  await expect(undo(page)).toBeVisible()
  await page.keyboard.press("Shift+Tab")
  await page.clock.runFor(9_000)
  await expect(undo(page)).toBeVisible()
  await page.clock.runFor(2_000)
  await expect(notice(page)).not.toHaveClass(/on/)

  // Con el puntero encima, igual
  await page.getByRole("button", { name: "La he hecho" }).click()
  await undo(page).hover()
  await page.clock.runFor(60_000)
  await expect(undo(page)).toBeVisible()
  await page.mouse.move(0, 0)
  await page.clock.runFor(11_000)
  await expect(notice(page)).not.toHaveClass(/on/)

  // Sin acción, 4 s
  await page.getByRole("button", { name: "No la hice" }).click()
  await undo(page).click()
  await page.mouse.move(0, 0)
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await page.clock.runFor(3_000)
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await page.clock.runFor(2_000)
  await expect(page.getByRole("status")).toHaveText("")
})
