import { readFileSync } from "node:fs"
import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// UX T4, Entrenar (auditoría UX del 2026-12-03): el descanso en el núcleo, que sobrevive a recargar y avisa al acabar
// (R4 P-04, UX-R10W-009); «Deshacer» de «Serie hecha» y de «Saltar» (R4 P-02); importar varios archivos con indicador
// (R3b C5); el historial delante (R3b C6); Hoy con la fuerza a medias (R3b C7); y el editor de rutina con su dirección y
// el borrador en el núcleo (decisión 6 del director, R3b C3). Lunes 16 de noviembre de 2026 (alta.ts): hoy toca fuerza.

const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page)
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const status = (page: Page) => page.getByRole("status")
const undo = (page: Page) => page.locator(".notice").getByRole("button", { name: "Deshacer" })
const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const timer = (page: Page) => page.getByRole("timer", { name: /^Descanso: quedan / })
/** Los segundos que quedan, del nombre del anillo («Descanso: quedan 1:42»). */
const left = async (page: Page) => {
  const [m, s] = (await timer(page).getAttribute("aria-label"))!.match(/(\d+):(\d\d)$/)!.slice(1).map(Number)
  return m * 60 + s
}

/** Empieza la fuerza de hoy desde Hoy y apunta la primera serie con 40 kg. */
async function firstSet(page: Page) {
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  await page.getByLabel("kg", { exact: true }).fill("40")
  await page.getByRole("button", { name: "Serie hecha" }).click()
}

test("el descanso sobrevive a recargar, la pestaña dice cuánto queda y al acabar lo avisa (R4 P-04, UX-R10W-009)", async ({ page }) => {
  await firstSet(page)
  await expect(timer(page)).toBeVisible()
  const total = await left(page)
  await expect(page).toHaveTitle(/^\d+:\d\d · Descanso$/)

  await page.clock.runFor(30_000)
  await page.reload()
  await expect(timer(page)).toBeVisible()  // antes: la sesión volvía a la serie y el descanso se perdía
  expect(await left(page)).toBeLessThanOrEqual(total - 30)
  await expect(page.getByText(/serie 1 apuntada$/)).toBeVisible()  // con la serie que lo empezó
  await page.getByRole("button", { name: "+15 s" }).click()
  const after = await left(page)
  expect(after).toBeGreaterThan(total - 30)

  // Al acabar: lo dice el aviso (también al lector de pantalla) y vuelve la serie; la pestaña recupera su título
  await page.clock.runFor((after + 1) * 1000)
  await expect(status(page)).toHaveText("Descanso terminado")
  await expect(page.getByRole("button", { name: "Serie hecha" })).toBeVisible()
  await expect(page).toHaveTitle(/· Brivel$/)
  // Quien vuelve más tarde ve hace cuánto acabó
  await page.clock.runFor(100_000)
  await page.reload()
  await expect(page.getByText(/^Descanso terminado hace 1:4\d$/)).toBeVisible()
})

test("«Serie hecha» y «Saltar» se deshacen, y la serie se borra también sin prisa (R4 P-02)", async ({ page }) => {
  await firstSet(page)
  await expect(status(page)).toHaveText(/^.+: serie 1 apuntada$/)
  await undo(page).click()
  await expect(status(page)).toHaveText("Deshecho")
  await expect(timer(page)).toHaveCount(0)
  await expect(page.getByText(/^0\/\d+ series$/)).toBeVisible()
  await expect(page.getByText(/^Serie 1 de \d+ ·/)).toBeVisible()  // de vuelta a la serie deshecha

  // «Saltar» se deshace con lo que le quede al descanso
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await page.getByRole("button", { name: "Saltar" }).click()
  await expect(status(page)).toHaveText("Descanso: saltado")
  await expect(timer(page)).toHaveCount(0)
  await undo(page).click()
  await expect(timer(page)).toBeVisible()

  // El camino fijo, sin límite de tiempo: «Borrar la serie» en el descanso
  await page.clock.runFor(11_000)
  await page.getByRole("button", { name: "Borrar la serie" }).click()
  await expect(status(page)).toHaveText(/^.+: serie 1 borrada$/)
  await expect(page.getByText(/^0\/\d+ series$/)).toBeVisible()
  await expect(page.getByText(/^Serie 1 de \d+ ·/)).toBeVisible()
  await expect(timer(page)).toHaveCount(0)
  // Y abierta desde la tabla de la sesión
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await page.getByRole("button", { name: "Saltar" }).click()
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await page.getByRole("button", { name: "Abrir la serie 1" }).first().click()
  await page.getByRole("button", { name: "Borrar la serie" }).click()
  await expect(page.getByText(/^0\/\d+ series$/)).toBeVisible()
})

test("Hoy enseña la fuerza a medias: «Seguir · 1 de N series» y sin «Hecha» (R3b C7)", async ({ page }) => {
  await firstSet(page)
  await page.getByRole("button", { name: "Terminar" }).click()
  await page.getByRole("button", { name: "Seguir más tarde" }).click()
  await seccion(page, "Hoy")
  const fuerza = page.getByRole("region", { name: "Fuerza" })
  await expect(fuerza.getByText("Fuerza a medias")).toBeVisible()
  await expect(fuerza.getByText(/^1 de \d+ series$/)).toBeVisible()
  await expect(fuerza.getByText("Hecha")).toHaveCount(0)
  await expect(fuerza.getByRole("button", { name: "Ya la he hecho" })).toHaveCount(0)

  // «Seguir» vuelve donde estaba, sin contar el tiempo de fuera; «Darla por terminada» la cierra y se deshace
  await page.clock.runFor(60 * 60_000)
  await fuerza.getByRole("button", { name: "Seguir" }).click()
  await expect(page.getByText("Entrenando · 0 min")).toBeVisible()
  await page.clock.runFor(12 * 60_000)
  await expect(page.getByText("Entrenando · 12 min")).toBeVisible()
  await page.getByRole("button", { name: "Terminar" }).click()
  const hoja = page.getByRole("dialog", { name: "¿Terminas aquí?" })
  await expect(hoja.getByText(/^Has hecho 1 de \d+ series\. Se guardan las que has apuntado\.$/)).toBeVisible()
  await hoja.getByRole("button", { name: "Volver al entreno" }).click()
  await expect(page.getByRole("button", { name: "Serie hecha" })).toBeVisible()
  await page.goBack()  // «atrás» del navegador: como «Seguir más tarde»
  await fuerza.getByRole("button", { name: "Darla por terminada" }).click()
  await expect(page.getByRole("status")).toHaveText("Fuerza guardada: 1 serie")
  await expect(fuerza.getByText("Hecha")).toBeVisible()
  await page.locator(".notice").getByRole("button", { name: "Deshacer" }).click()
  await expect(fuerza.getByText("Fuerza a medias")).toBeVisible()
})

test("«Terminar y guardar» cierra la fuerza con lo apuntado y el aviso con «Deshacer» se queda a la vista (n2)", async ({ page }) => {
  await firstSet(page)
  await page.getByRole("button", { name: "Terminar" }).click()
  await expect(page.locator(".notice")).not.toHaveClass(/on/)  // el aviso de la serie no tapa la hoja
  await page.getByRole("button", { name: "Terminar y guardar" }).click()
  await expect(page.getByRole("region", { name: "Fuerza" }).getByText("Hecha")).toBeVisible()
  await expect(page.locator(".notice").getByRole("button", { name: "Deshacer" })).toBeVisible()
})

test("«Ya la he hecho» guarda la lista tal cual o corregida, sin descansos (n2)", async ({ page }) => {
  const fuerza = page.getByRole("region", { name: "Fuerza" })
  await fuerza.getByRole("button", { name: "Ya la he hecho" }).click()
  const hoja = page.getByRole("dialog", { name: "Apuntar lo que ya hiciste" })
  await expect(hoja.getByRole("button", { name: "Guardar tal cual" })).toBeVisible()
  const primero = hoja.getByRole("listitem").first()
  await primero.getByRole("button").click()
  await primero.getByLabel("Series").fill("2")
  await primero.getByLabel("Repeticiones").fill("9")
  await primero.getByLabel("Peso (kg)").fill("42,5")
  await expect(primero.getByText("2 × 9 · 42,5 kg")).toBeVisible()
  if (process.env.CAPTURAS) await page.screenshot({ path: `${process.env.CAPTURAS}/fuerza-ya-hecha.png` })
  await hoja.getByRole("button", { name: "Guardar", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText(/^Fuerza guardada: \d+ series$/)
  await expect(fuerza.getByText("Hecha")).toBeVisible()
  await fuerza.getByRole("button", { name: "Ver las series" }).click()
  await expect(page.getByRole("button", { name: "Cerrar", exact: true })).toBeVisible()  // ya hecha: no se entrena, se mira
  await expect(page.getByRole("timer")).toHaveCount(0)
})

test("Entrenar abre la fuerza del plan y deja «Entrenar sin rutina» debajo; a medias, solo «Seguir» (decisión 3, R3b C1)", async ({ page }) => {
  await seccion(page, "Entrenar")
  await expect(page.getByText("Sustituye a la fuerza de hoy hasta que la descartes.")).toBeVisible()
  await expect(page.getByRole("button", { name: "Entrenar sin rutina" })).toBeVisible()
  await page.getByRole("button", { name: "Empezar la fuerza de hoy" }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Fuerza", exact: true })).toBeVisible()  // la del plan
  await page.getByLabel("kg", { exact: true }).fill("40")
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await page.getByRole("button", { name: "Terminar" }).click()
  await page.getByRole("button", { name: "Seguir más tarde" }).click()
  await seccion(page, "Entrenar")
  await expect(page.getByRole("button", { name: "Seguir con la fuerza" })).toBeVisible()
  // Una sin rutina escondería la del plan a medias: ni el enlace ni el aviso
  await expect(page.getByRole("button", { name: "Entrenar sin rutina" })).toHaveCount(0)
  await expect(page.getByText(/Sustituye a la fuerza/)).toHaveCount(0)
})

test("importar varios archivos a la vez, con el botón ocupado mientras tanto y un error por archivo (R3b C5)", async ({ page }) => {
  await seccion(page, "Entrenar")
  await page.getByRole("button", { name: /^Actividades/ }).click()
  // Lo que dice el botón mientras importa: importFit es síncrono y antes no llegaba a pintarse
  await page.evaluate(() => {
    const seen: string[] = ((window as any).__ocupado = [])
    new MutationObserver(() => document.querySelectorAll("button[aria-busy=true]").forEach((b) => seen.push(b.textContent!)))
      .observe(document.body, { subtree: true, childList: true, characterData: true, attributes: true })
  })
  const fit = readFileSync("e2e/fixtures/salida.fit")
  await page.getByLabel("Archivo de actividad").setInputFiles([
    { name: "salida.fit", mimeType: "application/octet-stream", buffer: fit },
    { name: "roto.fit", mimeType: "application/octet-stream", buffer: Buffer.from("no es un fit") },
  ])
  await expect(status(page)).toHaveText(/^Actividad importada\. roto\.fit: .+/)
  await expect(page.getByRole("dialog")).toHaveCount(0)  // con varios, la lista; con uno se abriría la actividad
  expect(await page.evaluate(() => (window as any).__ocupado)).toContain("Importando 2 de 2…")
  await expect(page.getByRole("button", { name: "Importar archivos FIT, GPX o TCX" })).not.toHaveAttribute("aria-busy", "true")
})

test("la ficha pone tu historial delante, la Biblioteca tus ejercicios arriba y, sin resultados, crear uno (R3b C6)", async ({ page }) => {
  // Sin historial, la ficha lo dice
  await seccion(page, "Entrenar")
  await page.getByRole("button", { name: /^Biblioteca de ejercicios/ }).click()
  await expect(page.getByRole("heading", { name: "Tus ejercicios" })).toHaveCount(0)
  await page.getByLabel("Buscar").fill("sentadilla copa")
  await page.locator("button.option").first().click()
  await expect(page.getByRole("dialog").getByText(/^Aún no lo has hecho/)).toBeVisible()
  await page.getByRole("dialog").getByRole("button", { name: "Cerrar" }).click()
  // Sin resultados: crear el ejercicio con lo buscado
  await page.getByLabel("Buscar").fill("remo con piano")
  await page.getByRole("button", { name: "Nuevo ejercicio «remo con piano»" }).click()
  await expect(page.getByRole("dialog", { name: "Nuevo ejercicio" }).getByLabel("Nombre")).toHaveValue("remo con piano")
  await page.getByRole("dialog", { name: "Nuevo ejercicio" }).getByRole("button", { name: "Cancelar" }).click()

  // Con una serie apuntada: el enlace de la sesión lo dice, y en la ficha el historial va antes que la técnica
  await seccion(page, "Hoy")
  await firstSet(page)
  await page.getByRole("button", { name: "Saltar" }).click()
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await page.getByRole("button", { name: "Abrir la serie 1" }).first().click()
  await page.getByRole("button", { name: "Cómo se hace · Tu historial" }).click()
  const sheet = page.getByRole("dialog", { name: "Ficha del ejercicio" })
  await expect(sheet.getByRole("heading", { name: "Tu historial" })).toBeInViewport()
  await expect(sheet.locator("details.fold > summary", { hasText: "Cómo se hace" })).toBeVisible()
  await sheet.getByRole("button", { name: "Cerrar" }).click()

  // «Tus ejercicios», arriba de la Biblioteca: 3 toques sin buscar (T14)
  await page.getByRole("button", { name: "Terminar" }).click()
  await page.getByRole("button", { name: "Seguir más tarde" }).click()
  await seccion(page, "Entrenar")
  await page.getByRole("button", { name: /^Biblioteca de ejercicios/ }).click()
  await expect(page.getByRole("heading", { name: "Tus ejercicios" })).toBeVisible()
  await page.locator("button.row-button", { hasText: "última vez: lunes 16 de noviembre" }).first().click()
  await expect(page.getByRole("dialog", { name: "Ficha del ejercicio" }).getByRole("heading", { name: "Tu historial" })).toBeVisible()
})

test("el editor de rutina tiene su dirección, no pierde lo escrito y añade varios ejercicios a la vez (decisión 6, R3b C3)", async ({ page }) => {
  let taps = 0
  const tap = async (f: () => Promise<unknown>) => { taps++; await f() }
  await tap(() => seccion(page, "Entrenar"))
  await tap(() => page.getByRole("button", { name: /^Rutinas de fuerza/ }).click())
  await tap(() => page.getByRole("button", { name: "Nueva rutina" }).click())
  await expect(page).toHaveURL(/\/entrenar\/rutinas\/nueva$/)
  await expect(page.getByRole("heading", { level: 1, name: "Nueva rutina" })).toBeFocused()
  await expect(page.getByRole("navigation", { name: "Secciones" })).toHaveCount(0)  // a pantalla completa
  await page.getByLabel("Nombre").fill("Pierna")
  await tap(() => page.getByRole("button", { name: "lunes" }).click())
  await tap(() => page.getByRole("button", { name: "jueves" }).click())

  // Recargar o ir atrás no pierde nada: Rutinas enseña el borrador y lo retoma
  await page.reload()
  await expect(page.getByLabel("Nombre")).toHaveValue("Pierna")
  await page.goBack()
  await expect(page.getByRole("button", { name: /^Pierna · Borrador sin guardar/ })).toBeVisible()
  await page.getByRole("button", { name: /^Pierna · Borrador sin guardar/ }).click()
  await expect(page.getByRole("button", { name: "jueves" })).toHaveAttribute("aria-pressed", "true")

  // Varios ejercicios de una vez, con casillas
  await tap(() => page.getByRole("button", { name: "Añadir ejercicios" }).click())
  const picker = page.getByRole("dialog", { name: "Añadir ejercicios" })
  for (const name of ["Sentadilla con barra", "Peso muerto rumano", "Zancada con barra", "Remo con mancuerna"]) {
    await picker.getByLabel("Buscar").fill(name)
    await tap(() => picker.getByRole("checkbox", { name: new RegExp(`^${name} [A-ZÁÉÍÓÚ]`) }).check())
  }
  await tap(() => picker.getByRole("button", { name: "Añadir 4" }).click())
  await expect(page.locator(".routine-exercise")).toHaveCount(4)
  await tap(() => page.getByRole("button", { name: "Guardar" }).click())
  await expect(status(page)).toHaveText("Rutina guardada")
  await expect(page.getByRole("button", { name: /^Pierna · 4 ejercicios · lunes, jueves$/ })).toBeVisible()
  expect(taps, "T13: toques para crear una rutina de 4 ejercicios (antes 14, más 3 desplazamientos)").toBeLessThanOrEqual(12)

  // Otra el mismo lunes: lo avisa antes de guardar, y «Cancelar» con cambios pregunta
  await page.getByRole("button", { name: "Nueva rutina" }).click()
  await page.getByLabel("Nombre").fill("Torso")
  await page.getByRole("button", { name: "lunes" }).click()
  await expect(page.getByText("El lunes era de «Pierna»: al guardar, pasa a «Torso».")).toBeVisible()
  await page.getByRole("button", { name: "Cancelar" }).click()
  await page.getByRole("dialog", { name: "¿Descartar los cambios?" }).getByRole("button", { name: "Descartar" }).click()
  await expect(page.getByRole("button", { name: /Borrador sin guardar/ })).toHaveCount(0)
})
