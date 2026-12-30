import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// Rendimiento con un año de datos, como la cuenta «llena» de la auditoría del 2026-12-03 (R10w): un año de reloj y
// báscula, 180 entrenos del reloj, 26 semanas de fuerza (1.560 series), 104 medidas, 90 días hechos y 120 actividades.
// Con ella, tocar una pestaña o «Serie hecha» congelaba la web 1,5–3,9 s y el descanso ocupaba toda la CPU
// (UX-R10W-001, UX-R10W-002), porque cada pintado volvía a calcular su pantalla. Mide cada toque como el INP (Event
// Timing: lo que tarda desde el toque hasta que se pinta) y falla si pasa de su tope.
//
// Trinquete: los topes son unas 3 veces lo medido el 2026-12-08 en local, sin limitar la CPU (entre paréntesis: antes
// de guardar lo calculado → después), para que el CI, más lento y con otras pruebas a la vez, no falle por ruido; y
// quedan muy por debajo de lo de antes. Si algo los baja de verdad, bájalos; no los subas sin el motivo escrito aquí.
const TOPE_MS: Record<string, number> = {
  "Calendario (pestaña)": 200,  // (672 → 96 → 88): sin el plan entero, que solo se calcula en su pantalla (R3a P8 A)
  "Calendario: mes siguiente": 150,  // (608 → 48)
  "Calendario: tocar otro día": 100,  // (589 en la auditoría, R3a P8 → 16): el mes ya calculado no se repite
  "Calendario otra vez": 150,  // (592 → 40): ya calculado, no se repite el trabajo
  "Progreso (pestaña)": 300,  // (952 → 88)
  "Progreso otra vez": 150,  // (920 → 40)
  "Hoy (pestaña)": 150,  // (168 → 24)
  "Entrenar sin rutina (abrir la sesión)": 200,  // (472 → 64)
  "Elegir ejercicio": 200,  // (864 → 64)
  "Serie hecha": 200,  // (880 → 72)
  "Descanso: +15 s": 150,  // (552 → 24): antes esperaba a la CPU, ocupada por el descanso
}
const DESCANSO_CPU = 0.1  // fracción de la CPU con el descanso en marcha (1,10 → 0,003)

/** Rellena la cuenta del alta con un año de datos, relativos al día del reloj fijado (como 00-preparar.spec.ts de R10w). */
async function llenar(page: Page) {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: /^Actividades/ }).click()
  await page.getByLabel("Archivo de actividad").setInputFiles("e2e/fixtures/salida.fit")  // la base de las 120 actividades
  // Con un solo archivo, el detalle se abre solo, y desde AC-1 es una pantalla con su ruta, no un diálogo
  await expect(page.getByRole("heading", { level: 1, name: "Bici", exact: true })).toBeVisible()
  await page.getByRole("button", { name: "Volver" }).click()  // la cabecera del detalle vuelve a Actividades
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    const hoy = new Date(); hoy.setHours(12, 0, 0, 0)
    const dia = (n: number) => { const d = new Date(hoy); d.setDate(d.getDate() - n); return d.toISOString().slice(0, 10) }
    const ruido = (i: number, a: number) => Math.sin(i * 12.9898) * a
    const days = [...Array(365)].map((_, k) => ({
      date: dia(364 - k), sleepMinutes: 420 + ruido(k, 50), hrv: 55 + ruido(k + 1, 10), restingHr: 54 + ruido(k + 2, 4),
      weightKg: 76 - k / 120 + ruido(k + 3, 0.6), steps: 9000 + ruido(k + 4, 3000), vo2max: 48 + k / 200,
      deepSleepMinutes: 80 + ruido(k + 5, 15), remSleepMinutes: 95 + ruido(k + 6, 20), spo2: 96 + ruido(k + 7, 1.5),
      respiratoryRate: 14 + ruido(k + 8, 1), bodyFat: 18 - k / 200, stress: 30 + ruido(k + 9, 10),
    }))
    const workouts = [...Array(180)].map((_, k) => ({ id: `w${k}`, sport: k % 3 ? "running" : "cycling", start: `${dia(k * 2)}T07:30:00`,
      minutes: 45 + (k % 4) * 10, avgHr: 145 + ruido(k, 8), maxHr: 172, zoneSeconds: [600, 1200, 600, 200, 50], distanceMeters: k % 3 ? 9000 : 25000 }))
    data.health = { source: "Health Connect", days, workouts, syncedAt: dia(0) }
    const ejercicios = ["Sentadilla con barra", "Press de banca con mancuernas", "Peso muerto rumano", "Press militar con mancuernas", "Dominadas o negativas"]
    const sets: unknown[] = []
    for (let s = 0; s < 26; s++) for (const d of [1, 3, 5]) for (const [j, ex] of ejercicios.entries()) for (let n = 1; n <= 4; n++)
      sets.push({ date: dia(s * 7 + d), exercise: ex, set: n, weightKg: ex.startsWith("Dominadas") ? null : 40 + j * 5 + (26 - s), reps: 8 + (n % 2), rir: 2 })
    data.sets = sets
    data.measurements = [...Array(52)].flatMap((_, k) => [{ date: dia(k * 7), kind: "weight", value: 76 - k / 20 }, { date: dia(k * 7), kind: "waist", value: 84 + k / 30 }])
    data.manualDone = [...Array(90)].map((_, k) => ({ date: dia(k), sport: k % 2 ? "running" : "strength" }))
    const base = data.activities[0]
    data.activities = [...Array(120)].map((_, k) => ({ ...base, id: `${base.id}-${k}`, start: `${dia(k * 3)}T${base.start.slice(11)}` }))
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  await page.reload()
  await expect(page.getByRole("navigation", { name: "Secciones" })).toBeVisible()
}

/** El toque más lento de lo que hace `f`, en ms (Event Timing agrupa por interacción, como el INP; < 16 ms cuenta 0). */
async function medir(page: Page, f: () => Promise<unknown>) {
  await page.evaluate(() => { (window as any).__toques = [] })
  await f()
  await page.waitForTimeout(300)  // las entradas llegan después de pintar
  return page.evaluate(() => Math.max(0, ...(window as any).__toques as number[]))
}

/** Mide cada toque desde que carga la página; el alta y un año de datos. */
async function preparar(page: Page) {
  await page.addInitScript(() => {
    const w = window as any
    w.__toques = []
    new PerformanceObserver((l) => { for (const e of l.getEntries() as any[]) if (e.interactionId) w.__toques.push(e.duration) })
      .observe({ type: "event", buffered: true, durationThreshold: 16 } as PerformanceObserverInit)
  })
  await alta(page)
  await llenar(page)
  // CPU=4 frena la CPU como un móvil corriente (la medida de la auditoría); los topes de aquí son sin frenar
  if (process.env.CPU) await (await page.context().newCDPSession(page)).send("Emulation.setCPUThrottlingRate", { rate: Number(process.env.CPU) })
}

test("con un año de datos, los toques no se congelan y el descanso no ocupa la CPU", async ({ page }) => {
  test.setTimeout(120_000)
  await preparar(page)
  await page.waitForTimeout(1000)  // lo que queda del arranque no cuenta en el primer toque

  const medido: Record<string, number> = {}
  const toque = async (nombre: string, f: () => Promise<unknown>) => { medido[nombre] = await medir(page, f) }
  const seccion = (nombre: string) => page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
  const titulo = (texto: string) => expect(page.getByRole("heading", { level: 1, name: texto, exact: true })).toBeVisible()

  await toque("Calendario (pestaña)", async () => { await seccion("Calendario"); await expect(page.getByRole("button", { name: "Mes siguiente" })).toBeVisible() })
  await toque("Calendario: mes siguiente", () => page.getByRole("button", { name: "Mes siguiente" }).click())
  await toque("Calendario: tocar otro día", async () => {
    await page.getByRole("gridcell", { name: /^Jueves 10 de diciembre/ }).click()
    await expect(page.getByRole("heading", { level: 2, name: "Jueves 10 de diciembre" })).toBeVisible()
  })
  await toque("Progreso (pestaña)", async () => { await seccion("Progreso"); await titulo("Progreso") })
  await toque("Calendario otra vez", async () => { await seccion("Calendario"); await expect(page.getByRole("button", { name: "Mes siguiente" })).toBeVisible() })
  await toque("Progreso otra vez", async () => { await seccion("Progreso"); await titulo("Progreso") })
  await toque("Hoy (pestaña)", async () => { await seccion("Hoy"); await titulo("Hoy") })

  await seccion("Entrenar")
  await toque("Entrenar sin rutina (abrir la sesión)", async () => {
    await page.getByRole("button", { name: "Entrenar sin rutina" }).click()
    await expect(page.getByRole("button", { name: "Cerrar", exact: true })).toBeVisible()  // la fuerza de hoy ya está hecha: otro entreno no cuenta tiempo
  })
  await page.getByRole("button", { name: "Añadir ejercicio" }).click()
  const lista = page.getByRole("dialog", { name: "Añadir ejercicio" })
  await lista.getByLabel("Buscar").fill("Sentadilla con barra")
  await toque("Elegir ejercicio", () => lista.getByRole("button", { name: /^Sentadilla con barra [A-Z]/ }).click())
  await toque("Serie hecha", async () => { await page.getByRole("button", { name: "Serie hecha" }).click(); await expect(page.getByRole("button", { name: "Saltar" })).toBeVisible() })

  // Con el descanso en marcha, la CPU queda libre: solo se pinta la cuenta atrás
  const cdp = await page.context().newCDPSession(page)
  await cdp.send("Performance.enable")
  const script = async () => ((await cdp.send("Performance.getMetrics")).metrics.find((m) => m.name === "ScriptDuration")?.value ?? 0)
  const antes = await script()
  await page.waitForTimeout(3000)
  const cpu = (await script() - antes) / 3
  await toque("Descanso: +15 s", () => page.getByRole("button", { name: "+15 s" }).click())

  // Con CAPTURAS, Progreso entero con un año de datos a 320 y 1280 px: hasta T5 no había ni una captura de las
  // gráficas con datos de verdad (R7, «Sin comprobar»)
  if (process.env.CAPTURAS) {
    await page.goto("/progreso")  // por la dirección: desde la sesión de fuerza no están las secciones
    for (const abrir of ["Tu cuerpo", "Carga y frescura", "Minutos por semana", "Actividades recientes"]) {
      await page.getByRole("strong").filter({ hasText: abrir }).click()
    }
    await page.getByRole("button", { name: /^Rodaje|^Bici|^Carrera/ }).first().click().catch(() => {})
    for (const ancho of [320, 1280]) {
      await page.setViewportSize({ width: ancho, height: 1200 })
      await page.screenshot({ path: `${process.env.CAPTURAS}/progreso-lleno-${ancho}.png`, fullPage: true })
    }
  }

  console.log(`Rendimiento con un año de datos (ms): ${JSON.stringify(medido)}; CPU en el descanso: ${cpu.toFixed(3)}`)
  for (const [nombre, tope] of Object.entries(TOPE_MS)) expect.soft(medido[nombre], nombre).toBeLessThanOrEqual(tope)
  expect(cpu, "fracción de CPU con el descanso en marcha").toBeLessThanOrEqual(DESCANSO_CPU)
})

// Mover cambia los datos: el núcleo vuelve a calcular el mes y el día, pero ya no el plan entero, que solo se pide en su
// pantalla (R3a P8 A). Aparte de la prueba de arriba, para no cambiar lo que mide «Hoy (pestaña)» tras un cambio.
const TOPE_MOVER_MS: Record<string, number> = {
  "Calendario: abrir «Mover»": 100,  // (24)
  "Calendario: mover a otro día": 200,  // (96 → 88; con CPU=4, 360 → 264): el criterio de R3a P8, < 200 ms
}

test("con un año de datos, mover una sesión en el Calendario responde al momento (R3a P8)", async ({ page }) => {
  test.setTimeout(120_000)
  await preparar(page)
  await page.waitForTimeout(1000)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Calendario", exact: true }).click()
  await page.getByRole("gridcell", { name: /^Miércoles 18 de noviembre/ }).click()
  const medido: Record<string, number> = {}
  medido["Calendario: abrir «Mover»"] = await medir(page, async () => {
    await page.getByRole("button", { name: "Moverla a otro día" }).click()
    await expect(page.getByRole("dialog", { name: /^Mover «/ })).toBeVisible()
  })
  medido["Calendario: mover a otro día"] = await medir(page, async () => {
    await page.getByRole("dialog", { name: /^Mover «/ }).getByRole("button", { name: /^Mover aquí/ }).first().click()
    await expect(page.getByRole("status")).toHaveText(/: movida al /)
  })
  console.log(`Mover con un año de datos (ms): ${JSON.stringify(medido)}`)
  for (const [nombre, tope] of Object.entries(TOPE_MOVER_MS)) expect.soft(medido[nombre], nombre).toBeLessThanOrEqual(tope)
})

// m-calendario: «Calendario por debajo de 200 ms también con el móvil lento». Con la CPU frenada ×4 (como un móvil
// corriente), abrir el Calendario, cambiar de mes, tocar otro día y mover una sesión. Antes, en esta misma máquina,
// frenada ×4: abrir 232 ms, mes siguiente 96, otro día 24, mover 272. Ahora: ~110, ~90, ~30 y ~150. Lo que lo bajó:
// planes de semana y estado de hoy que sobreviven a un cambio de datos, una pasada (no una por día) sobre las series y
// las actividades del año, no recalcular medallas al mover, y calcular el Calendario de hoy con la pantalla quieta
// (App.tsx, `warmCalendar`). Sin ese cálculo previo, abrir sigue siendo ~200 ms: lo que queda es planificar 6 semanas.
const TOPE_FRENADO_MS: Record<string, number> = {
  "Calendario (pestaña), CPU ×4": 200,
  "Calendario: mes siguiente, CPU ×4": 200,
  "Calendario: tocar otro día, CPU ×4": 200,
  "Calendario: mover a otro día, CPU ×4": 200,
}

test("con un año de datos y la CPU frenada ×4, el Calendario responde en menos de 200 ms (m-calendario)", async ({ page }) => {
  test.setTimeout(180_000)
  await preparar(page)
  await (await page.context().newCDPSession(page)).send("Emulation.setCPUThrottlingRate", { rate: 4 })
  await page.reload()  // el arranque ya va frenado: el cálculo previo del Calendario también
  await expect(page.getByRole("navigation", { name: "Secciones" })).toBeVisible()
  await page.waitForTimeout(3000)
  const medido: Record<string, number> = {}
  medido["Calendario (pestaña), CPU ×4"] = await medir(page, async () => {
    await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Calendario", exact: true }).click()
    await expect(page.getByRole("button", { name: "Mes siguiente" })).toBeVisible()
  })
  await page.getByRole("gridcell", { name: /^Miércoles 18 de noviembre/ }).click()
  await page.getByRole("button", { name: "Moverla a otro día" }).click()
  await expect(page.getByRole("dialog", { name: /^Mover «/ })).toBeVisible()
  medido["Calendario: mover a otro día, CPU ×4"] = await medir(page, async () => {
    await page.getByRole("dialog", { name: /^Mover «/ }).getByRole("button", { name: /^Mover aquí/ }).first().click()
    await expect(page.getByRole("status")).toHaveText(/: movida al /)
  })
  medido["Calendario: mes siguiente, CPU ×4"] = await medir(page, () => page.getByRole("button", { name: "Mes siguiente" }).click())
  medido["Calendario: tocar otro día, CPU ×4"] = await medir(page, async () => {
    await page.getByRole("gridcell", { name: /^Jueves 10 de diciembre/ }).click()
    await expect(page.getByRole("heading", { level: 2, name: "Jueves 10 de diciembre" })).toBeVisible()
  })
  console.log(`Calendario con la CPU frenada ×4 (ms): ${JSON.stringify(medido)}`)
  for (const [nombre, tope] of Object.entries(TOPE_FRENADO_MS)) expect.soft(medido[nombre], nombre).toBeLessThanOrEqual(tope)
})
