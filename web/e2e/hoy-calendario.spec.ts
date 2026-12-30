import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// UX T3, «Hoy y Calendario» (auditoría del 2026-12-03, R3a): «Tu cuerpo hoy» con el porqué y las tres preguntas dentro
// (P1), cada widget abre su sitio (P2 y R4 P-11), mover en una hoja con «Intercambiar» (P4; decisión 10 del director),
// «Enviar al reloj» a la vista y una sola invitación a conectar (P7; decisión 7). El Calendario sin el plan entero (P8)
// lo mide rendimiento.spec.ts. Lunes 16 de noviembre de 2026 (alta.ts): plan de fuerza y carrera; hoy toca fuerza, el
// miércoles fuerza y el sábado fuerza y carrera.

const errors: string[] = []
test.beforeEach(async ({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page)
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

const cuerpo = (page: Page) => page.getByRole("region", { name: "Tu cuerpo hoy" })
const fuerza = (page: Page) => page.getByRole("region", { name: "Fuerza" })
const invitacion = (page: Page) => page.getByRole("region", { name: "¿Tienes reloj?" })
const linea = (page: Page) => page.getByRole("button", { name: "¿Tienes reloj? Conéctalo para enviarle la sesión." })
const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const undo = (page: Page) => page.locator(".notice").getByRole("button", { name: "Deshacer" })

async function anadir(page: Page, nombre: string) {
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  const sheet = page.getByRole("dialog", { name: "Añadir a Hoy" })
  await sheet.getByRole("button", { name: new RegExp(`^${nombre}`) }).click()
  await sheet.getByRole("button", { name: /Medio · dos por fila/ }).click()
}

test("«Tu cuerpo hoy» dice el porqué y lleva dentro las tres preguntas, sin texto falso ni widget aparte (R3a P1)", async ({ page }) => {
  const card = cuerpo(page)
  // Una línea y las preguntas; el porqué, a un toque (Gabriel, 2026-12-29: «mucha información»)
  await expect(card.locator(".state-title")).toHaveText("Primera semana: suave")
  await expect(card).not.toContainText("Cada semana que cumples")
  await card.getByRole("button", { name: "Por qué" }).click()
  await expect(card).toContainText("Primera semana. Cada semana que cumples, el plan sube un poco hasta tu meta")
  // Para qué sirven las preguntas, sin prometer un ajuste (UX-R03A-012); ya no hay widget «¿Cómo estás hoy?»
  await expect(card).toContainText("Sin datos de cómo has dormido. Contesta 3 preguntas y Brivel ajusta la sesión si hace falta.")
  await card.getByRole("button", { name: "Ocultar" }).click()
  await expect(card).not.toContainText("Cada semana que cumples")
  // La semana en tres cifras, entre el estado y la sesión
  await expect(page.getByRole("list", { name: "Tu semana en cifras" }).getByRole("listitem")).toHaveText([/Cardio.*0.min.*de \d+/, /Fuerza.*0.días.*de \d/, /Mañana.*martes/])
  await expect(page.getByRole("region", { name: "¿Cómo estás hoy?" })).toHaveCount(0)

  await card.getByRole("button", { name: "¿Cómo has dormido? 3 preguntas" }).click()
  await card.getByRole("button", { name: "Ajustar hoy" }).click()
  // Lo respondido, sobre cuánto, y que la sesión no cambia: nada de «ajustado» (UX-R01-002)
  await expect(card).toContainText("Tus respuestas, de 1 (mal) a 5 (bien): sueño 3, energía 3 y agujetas 3. La sesión queda como estaba.")
  await expect(card).not.toContainText("ajustad")

  // Se pueden cambiar, partiendo de lo respondido
  await card.getByRole("button", { name: "Cambiar mis respuestas" }).click()
  await expect(card.getByRole("radiogroup", { name: "Sueño" }).getByRole("radio", { name: "3", exact: true })).toBeChecked()
  for (const q of ["Sueño", "Energía"]) await card.getByRole("radiogroup", { name: q }).getByRole("radio", { name: "2", exact: true }).click()
  await card.getByRole("button", { name: "Ajustar hoy" }).click()
  await expect(card).toContainText("Tus respuestas, de 1 (mal) a 5 (bien): sueño 2, energía 2 y agujetas 3.")
  await expect(card).toHaveClass(/caution/)
  await expect(card.locator(".state-title")).toHaveText(/^Hoy toca /)
})

test("tras «Hoy no puedo», la tarjeta dice que hoy no entrenas y adónde va la sesión, no «Hoy descansas» (UX-R03A-002)", async ({ page }) => {
  await fuerza(page).getByRole("button", { name: "Detalles" }).click()
  await page.getByRole("button", { name: "Hoy no puedo entrenar" }).click()
  await expect(cuerpo(page).locator(".state-title")).toHaveText("Hoy no entrenas")
  await expect(cuerpo(page)).toContainText(/La fuerza (pasa al \p{L}+|no cabe en lo que queda de semana)\./u)
  await expect(cuerpo(page)).not.toContainText("Hoy descansas")
  await expect(page.getByRole("button", { name: "Prefiero entrenar hoy" })).toBeVisible()  // el camino de vuelta
})

test("cada widget abre su sitio desde su título y el atrás vuelve a Hoy; mantener pulsado solo abre el menú (R3a P2, R4 P-11)", async ({ page }) => {
  const week = page.getByRole("region", { name: "Esta semana" })
  await week.getByRole("button", { name: "Esta semana", exact: true }).click()
  await expect(page).toHaveURL(/\/calendario\/2026-11-16$/)
  await expect(page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Calendario" })).toHaveAttribute("aria-current", "page")
  await expect(page.getByRole("gridcell", { name: /^Lunes 16 de noviembre/ })).toHaveAttribute("aria-selected", "true")
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
  await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()

  // Con el dedo: mantener pulsado abre el menú y el toque de soltar no lleva a ningún sitio (crítica de R10w)
  const title = week.getByRole("button", { name: "Esta semana", exact: true })
  await title.dispatchEvent("pointerdown", { pointerType: "touch" })
  await page.clock.runFor(600)
  await title.dispatchEvent("pointerup", { pointerType: "touch" })
  await title.dispatchEvent("click")
  await expect(page.getByRole("menu", { name: "Opciones de Esta semana" })).toBeVisible()
  await expect(page).toHaveURL(/\/hoy$/)
  await page.keyboard.press("Escape")

  // Sin datos, el widget lleva a la conexión que los trae (en la web, Garmin); con datos, a lo suyo
  await anadir(page, "Sueño")
  await anadir(page, "Peso")
  await page.getByRole("region", { name: "Sueño" }).getByRole("button", { name: "Sueño", exact: true }).click()
  await expect(page).toHaveURL(/\/perfil\/ajustes\/garmin$/)
  await page.goBack()
  await page.getByRole("region", { name: "Peso" }).getByRole("button", { name: "Peso", exact: true }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Tus medidas" })).toBeVisible()
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
})

test("con datos del reloj, el widget de una métrica abre Progreso con ella abierta y el foco en ella (R3a P2)", async ({ page }) => {
  await anadir(page, "Sueño")
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    const dia = (n: number) => { const d = new Date(); d.setDate(d.getDate() - n); return d.toISOString().slice(0, 10) }
    data.health = { source: "Health Connect", days: [...Array(30)].map((_, n) => ({ date: dia(n), sleepMinutes: 400 + (n % 5) * 10 })), workouts: [], syncedAt: dia(0) }
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  await page.reload()
  await page.getByRole("region", { name: "Sueño" }).getByRole("button", { name: "Sueño", exact: true }).click()
  await expect(page).toHaveURL(/\/progreso\/cuerpo\/sleep$/)
  const metric = page.locator('[data-metric="sleep"]')
  await expect(metric).toHaveAttribute("aria-expanded", "true")
  await expect(metric).toBeFocused()
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
  // Con algo conectado (aquí, los datos del móvil) no se invita a conectar
  await expect(invitacion(page)).toHaveCount(0)
})

test("mover, en una hoja: los días ocupados se intercambian, los que no se pueden dicen por qué, y se deshace (R3a P4)", async ({ page }) => {
  // T6 con el destino ocupado, antes imposible: Calendario → miércoles → «Moverla a otro día» → «Intercambiar» (4 toques)
  await seccion(page, "Calendario")
  await page.getByRole("gridcell", { name: /^Miércoles 18 de noviembre/ }).click()
  await page.getByRole("button", { name: "Moverla a otro día" }).click()
  const sheet = page.getByRole("dialog", { name: "Mover «Fuerza»" })
  await expect(sheet.getByRole("heading", { name: "Mover «Fuerza»" })).toBeFocused()  // el lector empieza por lo que se mueve
  await expect(sheet).toContainText("Del miércoles 18 a otro día de esta semana. Solo cambia lo que muevas: si intercambias, la otra sesión pasa al miércoles 18.")
  const dia = (nombre: string) => sheet.getByRole("listitem").filter({ hasText: nombre })
  await expect(dia("Martes 17")).toContainText("Libre")
  await expect(dia("Sábado 21")).toContainText("Fuerza: pasa al miércoles 18")
  await expect(dia("Lunes 23 y después")).toContainText("Solo dentro de esta semana")
  await expect(dia("Lunes 23 y después").getByRole("button")).toHaveCount(0)  // no se elige: sin botón, con su motivo

  await sheet.getByRole("button", { name: "Intercambiar: Sábado 21" }).click()
  await expect(sheet).toHaveCount(0)
  await expect(page.getByRole("status")).toHaveText("Fuerza: intercambiada con la del sábado")
  await expect(page.getByText("La has movido aquí desde el sábado 21 de noviembre.")).toBeVisible()
  await page.getByRole("gridcell", { name: /^Sábado 21 de noviembre/ }).click()
  await expect(page.getByText("La has movido aquí desde el miércoles 18 de noviembre.")).toBeVisible()

  await undo(page).click()
  await expect(page.getByRole("status")).toHaveText("Deshecho")
  await expect(page.getByText(/La has movido aquí/)).toHaveCount(0)
})

test("«¿Tienes reloj?» sale una sola vez por pantalla, se cierra para siempre y deja la línea en el detalle (decisión 7, R3a P7)", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 })  // Hoy y el detalle en la misma pantalla: solo una de las dos
  await expect(invitacion(page)).toBeVisible()
  await expect(page.getByRole("complementary", { name: "Detalle de la sesión" })).toBeVisible()
  await expect(linea(page)).toHaveCount(0)
  await invitacion(page).getByRole("button", { name: "Conectar" }).click()
  await expect(page).toHaveURL(/\/perfil\/ajustes\/garmin$/)
  await page.goBack()

  await invitacion(page).getByRole("button", { name: "Cerrar" }).click()
  await expect(invitacion(page)).toHaveCount(0)
  await expect(linea(page)).toHaveCount(1)
  await page.reload()
  await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()
  await expect(invitacion(page)).toHaveCount(0)  // no vuelve
  await linea(page).click()
  await expect(page).toHaveURL(/\/perfil\/ajustes\/garmin$/)
})

test("con Garmin, «Enviar al reloj» está en la tarjeta de Hoy, a un toque, y dice que está enviando (R3a P7)", async ({ page }) => {
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    data.garminLink = { privateKey: "a", publicKey: "b", token: "buzon", since: "2026-11-10" }
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  let release = () => {}
  const sent = new Promise<void>((r) => { release = r })
  const bodies: string[] = []
  await page.route("**/api/garmin/**", async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith("/inbox")) return route.fulfill({ json: { items: [], more: false } })
    if (path.endsWith("/workouts")) { bodies.push(route.request().postData() ?? ""); await sent; return route.fulfill({ status: 204 }) }
    return route.fulfill({ status: 404 })
  })
  await page.reload()
  await expect(invitacion(page)).toHaveCount(0)  // conectado: nada que invitar
  await fuerza(page).getByRole("button", { name: "Enviar al reloj" }).click()  // 1 toque desde Hoy (antes, 2: Detalles)
  await expect(fuerza(page).getByRole("button", { name: "Enviando…" })).toHaveAttribute("aria-disabled", "true")
  release()
  await expect(page.getByRole("status")).toHaveText("Enviada a Garmin Connect: llegará a tu reloj al sincronizarlo")
  await expect(fuerza(page).getByRole("button", { name: "Enviar al reloj" })).toBeVisible()
  expect(bodies).toHaveLength(1)
  expect(JSON.parse(bodies[0])[0].sport).toBe("strength")
})

test("la semana del día elegido sale debajo del mes, y se mueve una sesión desde ella en dos toques (opción C, 2026-12-30)", async ({ page }) => {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Calendario" }).click()
  const week = page.getByRole("region", { name: "Esta semana, del 16 al 22" })
  await expect(week.getByRole("listitem")).toHaveCount(7)
  await expect(week).toContainText(/Fuerza 0 de \d.días/)
  // Tocar un día de la semana lo abre debajo, y el mes marca el mismo
  await week.getByRole("button", { name: /^Miércoles 18 de noviembre/ }).click()
  await expect(page).toHaveURL(/\/calendario\/2026-11-18$/)
  await expect(page.getByRole("heading", { level: 2, name: "Miércoles 18 de noviembre" })).toBeVisible()
  await expect(page.getByRole("gridcell", { selected: true })).toContainText("18")
  // Mover: el botón de la sesión y el día
  const mover = week.getByRole("button", { name: /^Mover / }).first()
  const cual = (await mover.getAttribute("aria-label"))!
  await mover.click()
  await page.getByRole("dialog").getByRole("button", { name: /^Mover aquí/ }).first().click()
  await expect(week.getByRole("button", { name: cual })).toHaveCount(0)
  await undo(page).click()
  await expect(week.getByRole("button", { name: cual })).toBeVisible()
})
