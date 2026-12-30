import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// El recorrido de un usuario nuevo en la web, de la portada a la biblioteca, con el reloj del navegador fijado en un lunes.

const errors: string[] = []

/** Alta completa: fuerza en gimnasio, corre, entrena a menudo, nacido en 1990. */
async function signUp(page: Page) {
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page)
}

/** Progreso va plegado en tarjetas de una línea: abre la que se llama así. */
const openFold = (page: Page, title: string) => page.locator("details.fold > summary", { hasText: title }).click()

async function openLibrary(page: Page) {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: /^Biblioteca de ejercicios/ }).click()  // su pantalla, ya con la lista
  return page.getByRole("main")
}


const count = async (library: ReturnType<Page["locator"]>) =>
  Number((await library.getByText(/^\d+ ejercicios$/).innerText()).split(" ")[0])

test.beforeEach(() => { errors.length = 0 })
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

test("la portada explica qué es y enlaza lo legal", async ({ page }) => {
  await page.goto("/")
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("El sistema operativo de tu cuerpo")
  await expect(page.getByRole("link", { name: "Privacidad" })).toBeVisible()
  await expect(page.getByRole("link", { name: "Términos" })).toBeVisible()
  await expect(page.getByRole("link", { name: "Código fuente" })).toBeVisible()
})

test("el alta lleva a Hoy con el objetivo, el plan de la semana y las cinco secciones", async ({ page }) => {
  await signUp(page)
  await expect(page.getByText(/Fuerza y músculo · semana 1 de subida/)).toBeVisible()
  await expect(page.getByRole("region", { name: "Esta semana" })).toBeVisible()
  await expect(page.getByText(/Fuerza de la semana por zona: /)).toBeVisible()
  for (const section of ["Hoy", "Calendario", "Entrenar", "Progreso", "Perfil"]) {
    await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: section }).click()
    await expect(page.getByRole("main").getByRole("heading").first()).toBeVisible()  // cada sección pinta algo
  }
})

test("sin plan: «Ya tengo mi rutina» pide solo el año y el aviso, y Hoy invita a crear la rutina", async ({ page }) => {
  page.on("pageerror", (e) => errors.push(String(e)))
  await page.clock.install({ time: new Date("2026-11-16T10:00:00") })
  await page.goto("/")
  await page.getByRole("button", { name: "Empezar" }).click()
  await page.getByRole("radio", { name: /Ya tengo mi rutina/ }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await expect(page.getByRole("img", { name: "Paso 2 de 3" })).toBeVisible()  // sin deportes, semana, fuerza ni nivel
  await page.getByRole("textbox", { name: "Año de nacimiento" }).fill("1990")
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("checkbox", { name: /Lo he leído/ }).check()
  await page.getByRole("button", { name: "Empezar" }).click()
  await expect(page.getByRole("heading", { name: "Empieza por tu rutina" })).toBeVisible()
  await expect(page.getByRole("button", { name: "Quiero un plan de Brivel" })).toBeVisible()
  await expect(page.getByText("0 de 2 días de fuerza")).toBeVisible()
  // Sin plan no hay sesión de Brivel que ajustar: ni «Tu cuerpo hoy» ni preguntas, y nada de «ya está ajustado» (R3a P1)
  await expect(page.getByRole("region", { name: "Tu cuerpo hoy" })).toHaveCount(0)
  await expect(page.getByText(/ajustad/)).toHaveCount(0)
  await page.getByRole("button", { name: "Nueva rutina" }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Nueva rutina" })).toBeVisible()  // el editor, sin pasar por Entrenar (R3b C3)
  await page.getByRole("button", { name: "Cancelar" }).click()  // sin cambios no pregunta, y vuelve a Hoy
  await expect(page.getByRole("heading", { name: "Empieza por tu rutina" })).toBeVisible()
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Perfil" }).click()
  await expect(page.locator("details.fold > summary", { hasText: "Deportes" })).toHaveCount(0)
  await expect(page.locator("details.fold > summary", { hasText: "Año de nacimiento" })).toBeVisible()
  // Pedir un plan después pregunta todo lo que faltaba
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Hoy" }).click()
  await page.getByRole("button", { name: "Quiero un plan de Brivel" }).click()
  // «Atrás» vuelve a Hoy sin plan, no a la portada, y sin perder nada (R3c P1)
  await page.getByRole("button", { name: "Atrás" }).click()
  await expect(page.getByRole("heading", { name: "Empieza por tu rutina" })).toBeVisible()
  await page.getByRole("button", { name: "Quiero un plan de Brivel" }).click()
  await page.getByRole("radio", { name: /Cardio y salud/ }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await expect(page.getByRole("heading", { name: "¿Qué deportes haces?" })).toBeVisible()
})

test("borrar mis datos desconecta antes Garmin y, sin red, no borra nada", async ({ page }) => {
  await signUp(page)
  // «¿Cómo estás hoy?» ya no dice que está ajustado cuando no lo está (UX-R01-002)
  await expect(page.getByText("Hoy ya está ajustado con tus respuestas o con los datos de tu reloj.")).toHaveCount(0)
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    data.garminLink = { privateKey: "a", publicKey: "b", token: "buzon", since: "2026-11-10" }
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  let online = false
  const disconnects: string[] = []
  await page.route("**/api/garmin/**", (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith("/inbox")) return route.fulfill({ json: { items: [], more: false } })
    if (path.endsWith("/disconnect")) {
      disconnects.push(route.request().headers()["authorization"])
      return online ? route.fulfill({ status: 204 }) : route.abort("internetdisconnected")
    }
    return route.fulfill({ status: 404 })
  })
  await page.reload()
  const pregunta = page.getByRole("dialog", { name: "¿Borrar todos tus datos?" })
  // En Ajustes › Tus datos, como en las apps; ya no en el pie de cada pantalla (decisión 8, R3c P6)
  await expect(page.getByRole("contentinfo")).toHaveCount(0)
  await page.goto("/perfil/ajustes")
  await page.getByRole("button", { name: "Borrar mis datos" }).click()
  await expect(pregunta).toContainText("Garmin se desconecta")
  await expect(pregunta.getByRole("button", { name: "Cancelar" })).toBeFocused()  // un Intro sin querer no borra nada
  await page.keyboard.press("Escape")
  await expect(pregunta).toHaveCount(0)
  expect(disconnects).toEqual([])
  await page.getByRole("button", { name: "Borrar mis datos" }).click()
  await pregunta.getByRole("button", { name: "Borrar" }).click()
  await expect(page.getByRole("status")).toHaveText("No se ha podido desconectar Garmin, así que no se ha borrado nada. Prueba con conexión.")
  await expect(page.getByRole("navigation", { name: "Secciones" })).toBeVisible()  // todo sigue ahí
  // la consola anota el corte de red simulado: no es un error de Brivel
  errors.splice(0, errors.length, ...errors.filter((e) => !/ERR_INTERNET_DISCONNECTED/.test(e)))

  online = true
  await page.getByRole("button", { name: "Borrar mis datos" }).click()
  await pregunta.getByRole("button", { name: "Borrar" }).click()
  await expect(page.getByRole("heading", { name: "El sistema operativo de tu cuerpo" })).toBeVisible()  // vuelve a la portada
  expect(disconnects).toEqual(["Bearer buzon", "Bearer buzon"])  // el servidor deja de recibir sus datos (UX-R03c-006)
})

test("exportar mis datos baja un archivo con la fecha, el mismo nombre que en las apps", async ({ page }) => {
  await signUp(page)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: "Ajustes" }).click()
  const download = page.waitForEvent("download")
  await page.getByRole("button", { name: /Exportar mis datos/ }).click()
  expect((await download).suggestedFilename()).toBe("brivel-datos-2026-11-16.json")
})

test("los datos siguen ahí al recargar la página", async ({ page }) => {
  await signUp(page)
  await page.reload()
  await expect(page.getByText(/Fuerza y músculo/)).toBeVisible()
  await expect(page.getByRole("navigation", { name: "Secciones" })).toBeVisible()  // sigue dentro, no en la portada
  await expect(page.getByRole("heading", { name: "El sistema operativo de tu cuerpo" })).toHaveCount(0)
})

test("en Perfil se escriben 45 minutos los siete días, y las conexiones están en Ajustes, tras la rueda", async ({ page }) => {
  await signUp(page)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: /^Tu semana/ }).click()  // su propia pantalla
  for (const day of ["lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"]) {
    await page.getByRole("spinbutton", { name: `Minutos el ${day}` }).fill("45")
  }
  await expect(page.getByText("7 días", { exact: true })).toBeVisible()
  await expect(page.getByText("5 h 15 min", { exact: true })).toBeVisible()
  await page.getByRole("button", { name: "Menos minutos el domingo" }).click()
  await expect(page.getByRole("spinbutton", { name: "Minutos el domingo" })).toHaveValue("30")
  await page.getByRole("button", { name: "Más minutos el domingo" }).click()
  await page.getByRole("button", { name: "Volver a Perfil" }).click()
  await expect(page.getByRole("button", { name: /^Tu semana/ })).toContainText("7 días · 5 h 15 min")
  await page.reload()
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: /^Tu semana/ }).click()  // su propia pantalla
  await expect(page.getByRole("spinbutton", { name: "Minutos el domingo" })).toHaveValue("45")
  await page.getByRole("button", { name: "Volver a Perfil" }).click()
  await expect(page.getByRole("heading", { name: "Conexiones" })).toHaveCount(0)
  await page.getByRole("button", { name: "Ajustes" }).click()
  await expect(page.getByRole("heading", { name: "Conexiones" })).toBeVisible()
  await expect(page.getByRole("button", { name: /intervals\.icu.*Sin conectar/ })).toBeVisible()
  await page.getByRole("button", { name: /intervals\.icu/ }).click()
  await expect(page.getByRole("checkbox", { name: "Renombrar mis actividades" })).toBeChecked()
  await page.getByRole("button", { name: "Volver a Ajustes" }).click()
  await page.getByRole("button", { name: "Volver a Perfil" }).click()
  await expect(page.getByRole("button", { name: /^Tu semana/ })).toBeVisible()
})

test("la biblioteca filtra por zona y búsqueda, y enseña la ficha con músculos y descripción", async ({ page }) => {
  await signUp(page)
  const library = await openLibrary(page)
  const all = await count(library)
  expect(all).toBeGreaterThan(1300)
  await expect(library.locator("button.option")).toHaveCount(60)  // por tramos, no los 1.310 de golpe
  await library.getByRole("button", { name: "Ver más" }).click()
  await expect(library.locator("button.option")).toHaveCount(120)

  await library.getByRole("group", { name: "Zona" }).getByRole("button", { name: "espalda", exact: true }).click()
  const back = await count(library)
  expect(back).toBeGreaterThan(50)
  expect(back).toBeLessThan(all)
  await expect(library.locator("button.option")).toHaveCount(60)  // el filtro vuelve al primer tramo

  await library.getByRole("group", { name: "Zona" }).getByRole("button", { name: "Todas" }).click()
  await library.getByLabel("Buscar").fill("curl femoral tumbado")
  await expect(library.locator("button.option").first()).toContainText("Curl femoral tumbado")
  await library.locator("button.option").first().click()
  const sheet = page.getByRole("dialog")
  await expect(sheet.getByRole("heading", { name: "Curl femoral tumbado" })).toBeVisible()
  await expect(sheet.getByText("Zona: pierna · Músculos: isquiotibiales")).toBeVisible()
  await expect(sheet.getByText(/Se mueve una sola articulación de la pierna/)).toBeVisible()
  await expect(sheet.getByText(/Se mide por/)).toHaveCount(0)  // la ficha no repite lo que ya dice la cabecera
  await sheet.getByRole("button", { name: "Cerrar" }).click()

  await library.getByLabel("Buscar").fill("zzzz")
  await expect(library.getByText("0 ejercicios")).toBeVisible()
})

test("el material del usuario se guarda y «solo con mi material» reduce la lista", async ({ page }) => {
  await signUp(page)
  const library = await openLibrary(page)
  const all = await count(library)
  const material = library.getByRole("group", { name: "Material" })
  await expect(material.getByRole("button", { name: "Mi material" })).toHaveCount(0)  // sin material indicado no hay nada que filtrar
  await openFold(page, "Tu material")
  const owned = library.locator("details.fold", { hasText: "Tu material" })
  await owned.getByRole("button", { name: "mancuernas", exact: true }).click()
  await expect(owned.getByRole("button", { name: "mancuernas", exact: true })).toHaveAttribute("aria-pressed", "true")
  await material.getByRole("button", { name: "Mi material" }).click()
  const mine = await count(library)
  expect(mine).toBeGreaterThan(100)
  expect(mine).toBeLessThan(all)

  await page.reload()
  await openLibrary(page)
  await openFold(page, "Tu material")
  await expect(page.locator("details.fold", { hasText: "Tu material" }).getByRole("button", { name: "mancuernas", exact: true })).toHaveAttribute("aria-pressed", "true")
})

test("la sesión de fuerza de hoy dice cómo calentar y se puede empezar", async ({ page }) => {
  await signUp(page)
  await expect(page.getByText("Lunes 16 de noviembre")).toBeVisible()
  await page.getByRole("button", { name: "Detalles" }).click()  // en el móvil, el detalle es otra pantalla
  await expect(page.getByText(/^Calentamiento \(10 min\): /)).toBeVisible()
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  await expect(page.getByText(/^0\/\d+ series$/)).toBeVisible()
  await expect(page.getByRole("button", { name: "Serie hecha" })).toBeVisible()
  await expect(page.getByRole("button", { name: "Cómo se hace" })).toBeVisible()
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await expect(page.getByText(/^Calentamiento \(10 min\): /)).toBeVisible()  // también dentro de la sesión
})

/** Añade un ejercicio a la fuerza sin rutina abierta, buscándolo por su nombre exacto. */
async function addExercise(page: Page, name: string) {
  await page.getByRole("button", { name: "Añadir ejercicio" }).click()
  const picker = page.getByRole("dialog", { name: "Añadir ejercicio" })
  await picker.getByLabel("Buscar").fill(name)
  await picker.getByRole("button", { name: new RegExp(`^${name} [A-ZÁÉÍÓÚ]`) }).click()
}

test("fuerza sin rutina: se monta sobre la marcha, con calentamiento, discos y superserie, y se puede descartar", async ({ page }) => {
  await signUp(page)
  const nav = page.getByRole("navigation", { name: "Secciones" })
  await nav.getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: "Entrenar sin rutina" }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Fuerza sin rutina" })).toBeVisible()
  await expect(page.getByText(/Tu entreno está vacío/)).toBeVisible()

  await addExercise(page, "Sentadilla con barra")
  await expect(page.getByRole("heading", { name: "Sentadilla con barra" })).toBeVisible()
  await expect(page.getByText("Serie 1 de 3 · 8–12 repeticiones")).toBeVisible()
  await page.getByLabel("kg", { exact: true }).fill("60")
  await expect(page.getByText("Por lado: 20 kg (barra de 20 kg)")).toBeVisible()  // (60 − 20) / 2

  // Una serie de calentamiento se suma a las tres de trabajo
  await page.locator("summary", { hasText: "Tipo de serie" }).click()  // en una fila que se abre (R4 P-03 B)
  await page.getByRole("group", { name: "Tipo de serie" }).getByRole("button", { name: "Calentamiento" }).click()
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await expect(page.getByText("1/4 series")).toBeVisible()
  await page.getByRole("button", { name: "Saltar" }).click()
  await expect(page.getByText("Serie 2 de 4 · 8–12 repeticiones")).toBeVisible()

  // Superserie con un segundo ejercicio: toca el que lleva menos series (el remo) y se descansa al acabar la ronda
  await addExercise(page, "Remo con mancuerna")
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await page.getByLabel("En superserie con el anterior").check()
  await expect(page.getByText("Superserie A", { exact: true })).toHaveCount(2)
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Serie" }).click()
  await expect(page.getByRole("heading", { name: "Remo con mancuerna" })).toBeVisible()
  await page.getByRole("button", { name: "Serie hecha" }).click()  // el remo cierra la ronda: descanso
  await page.getByRole("button", { name: "Saltar" }).click()
  await expect(page.getByRole("heading", { name: "Sentadilla con barra" })).toBeVisible()
  await page.getByRole("button", { name: "Serie hecha" }).click()  // de la sentadilla al remo, sin descanso
  await expect(page.getByRole("heading", { name: "Remo con mancuerna" })).toBeVisible()
  await expect(page.getByRole("button", { name: "Saltar" })).toHaveCount(0)

  // Hoy enseña la fuerza sin rutina en lugar de la del plan, y al descartarla vuelve el plan
  await page.getByRole("button", { name: "Terminar" }).click()
  await page.getByRole("button", { name: "Seguir más tarde" }).click()
  await nav.getByRole("button", { name: "Hoy" }).click()
  await expect(page.getByRole("heading", { name: "Fuerza sin rutina" })).toBeVisible()
  await nav.getByRole("button", { name: "Entrenar" }).click()
  await expect(page.getByText("2 ejercicios")).toBeVisible()
  await page.getByRole("button", { name: "Descartar el entreno" }).click()
  await page.getByRole("dialog", { name: "¿Descartar el entreno de hoy?" }).getByRole("button", { name: "Descartar" }).click()
  await expect(page.getByRole("button", { name: "Empezar la fuerza de hoy" })).toBeVisible()
  await nav.getByRole("button", { name: "Hoy" }).click()
  await expect(page.getByRole("heading", { name: "Fuerza sin rutina" })).toHaveCount(0)
  await expect(page.getByRole("region", { name: "Fuerza" })).toContainText("sentadilla copa")  // vuelve la del plan
})

test("en una sesión del plan se puede hacer otra serie de un ejercicio ya acabado", async ({ page }) => {
  await signUp(page)
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  const total = Number((await page.getByText(/^Serie 1 de \d+ ·/).textContent())!.match(/de (\d+)/)![1])
  const first = (await page.getByRole("heading", { level: 2 }).first().textContent())!
  for (let n = 1; n <= total; n++) {
    await page.getByLabel("kg", { exact: true }).fill("40")
    await page.getByRole("button", { name: "Serie hecha" }).click()
    await page.getByRole("button", { name: "Saltar" }).click()
  }
  const again = page.getByRole("button", { name: `Otra serie de ${first}` })
  await expect(again).toBeVisible()
  if (process.env.CAPTURAS) await page.screenshot({ path: `${process.env.CAPTURAS}/1-otra-serie.png`, fullPage: true })
  await again.click()
  await expect(page.getByText(new RegExp(`^Serie ${total + 1} de ${total + 1} ·`))).toBeVisible()
  if (process.env.CAPTURAS) await page.screenshot({ path: `${process.env.CAPTURAS}/2-serie-de-mas.png`, fullPage: true })
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await expect(page.getByText(new RegExp(`^${total + 1}/\\d+ series$`))).toBeVisible()
  // También desde la lista de la sesión, en cualquier ejercicio
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await expect(page.getByRole("button", { name: "Otra serie" }).first()).toBeVisible()
  if (process.env.CAPTURAS) await page.screenshot({ path: `${process.env.CAPTURAS}/3-lista-sesion.png`, fullPage: true })
})

test("la ficha de un ejercicio enseña su historial y sus marcas tras apuntar una serie", async ({ page }) => {
  await signUp(page)
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  await page.getByLabel("kg", { exact: true }).fill("40")
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await page.getByRole("button", { name: "Saltar" }).click()
  // De vuelta a la serie apuntada (la primera del primer ejercicio), por la tabla de la sesión
  await page.getByRole("radiogroup", { name: "Vista" }).getByRole("radio", { name: "Sesión" }).click()
  await page.getByRole("button", { name: "Abrir la serie 1" }).first().click()
  await page.getByRole("button", { name: "Cómo se hace" }).click()
  const sheet = page.getByRole("dialog", { name: "Ficha del ejercicio" })
  await expect(sheet.getByRole("heading", { name: "Tu historial" })).toBeVisible()
  await expect(sheet.getByText("Más peso")).toBeVisible()
  await expect(sheet.getByText(/^40 kg × \d+$/).first()).toBeVisible()
})

test("Progreso enseña tu tendencia de 7 días y cómo ha cambiado en 4 semanas", async ({ page }) => {
  await signUp(page)
  // 60 días de Health Connect: sueño que sube de 6,5 h a 7 h, con alguna mala noche
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    const today = new Date(); today.setHours(12)
    const days = [...Array(60)].map((_, i) => {
      const d = new Date(today); d.setDate(d.getDate() - 60 + i)
      return { date: d.toISOString().slice(0, 10), sleepMinutes: (i < 30 ? 390 : 420) + (i % 7 === 3 ? -80 : (i % 3) * 10), restingHr: 58 - i / 20 }
    })
    data.health = { source: "Health Connect", days, workouts: [], syncedAt: days[59].date }
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  await page.reload()
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Progreso" }).click()
  await page.getByRole("strong").filter({ hasText: "Tu cuerpo" }).click()
  await expect(page.getByText(/^Duermes \d+ min más que hace 4 semanas$/)).toBeVisible()
  await page.locator("button.metric", { hasText: /^Sueño/ }).click()
  await expect(page.getByText("Tu tendencia", { exact: true })).toBeVisible()
  await expect(page.getByText("Tu rango", { exact: true })).toBeVisible()
  // Empieza en 30 días; con 7, la gráfica empieza hace 6 días
  const periods = page.getByRole("group", { name: "Periodo de Sueño" })
  await expect(periods.getByRole("button", { name: "30 días" })).toHaveAttribute("aria-pressed", "true")
  const card = page.locator(".metric-detail").first()
  if (process.env.CAPTURAS) await page.locator("button.metric", { hasText: /^Sueño/ }).locator("..").screenshot({ path: `${process.env.CAPTURAS}/tendencia-30.png` })
  await periods.getByRole("button", { name: "7 días" }).click()
  await expect(periods.getByRole("button", { name: "7 días" })).toHaveAttribute("aria-pressed", "true")
  await expect(card.locator(".trend-dot")).toHaveCount(7)
  // El resumen en texto es el nombre de la gráfica y cambia con el periodo (R7 P3, UX-R07-006)
  await expect(card.getByRole("img")).toHaveAttribute("aria-label", /^Sueño, últimos 7 días:.*7 días con dato/)
  // Y los pies llevan cifra, no solo fecha
  await expect(card.locator(".trend-dates")).toContainText(" h")
  // Las barras de la semana se leen: tienen nombre y dicen por qué están vacías (R7 P5)
  await page.getByRole("strong").filter({ hasText: "Minutos por semana" }).click()
  await expect(page.getByRole("img", { name: "Aún no hay semanas con actividad. Saldrán al entrenar." })).toBeVisible()
  if (process.env.CAPTURAS) await page.locator("button.metric", { hasText: /^Sueño/ }).locator("..").screenshot({ path: `${process.env.CAPTURAS}/tendencia-7.png` })

  // La tesela abre su métrica ya desplegada: 90 días en 2 toques desde Progreso (R3c P5, UX-R03c-004, meta ≤ 3)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Progreso" }).click()
  await page.locator("button.tile-link", { hasText: /^Sueño/ }).click()
  const fila = page.locator("button.metric", { hasText: /^Sueño/ })
  await expect(fila).toHaveAttribute("aria-expanded", "true")
  await page.getByRole("group", { name: "Periodo de Sueño" }).getByRole("button", { name: "90 días" }).click()
  await expect(page.getByRole("group", { name: "Periodo de Sueño" }).getByRole("button", { name: "90 días" }))
    .toHaveAttribute("aria-pressed", "true")
})

test("Progreso guarda las medidas corporales y rechaza las imposibles", async ({ page }) => {
  await signUp(page)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Progreso" }).click()
  await page.locator("button.row-button", { hasText: /^Tus medidas/ }).click()
  const measures = page.getByRole("main")
  await measures.getByRole("group", { name: "Medida" }).getByRole("button", { name: "Cintura" }).click()
  await measures.getByLabel("Valor (cm)").fill("82,5")
  await measures.getByRole("button", { name: "Apuntar" }).click()
  await expect(page.getByRole("status")).toHaveText("Medida apuntada")
  await expect(measures.getByRole("button", { name: /Cintura.*82,5 cm/ })).toBeVisible()
  await measures.getByLabel("Valor (cm)").fill("5")
  await measures.getByRole("button", { name: "Apuntar" }).click()
  await expect(measures.locator("#medida-error")).toHaveText("Cintura: entre 30 y 250 cm")  // junto al campo, no en el aviso
  await page.reload()
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Progreso" }).click()
  // Los cuatro de arriba, de serie; desde T5 cada tesela abre su métrica (R3c P5)
  await expect(page.locator("button.tile-link", { hasText: /^Peso/ })).toBeVisible()
  await page.locator("button.row-button", { hasText: /^Tus medidas/ }).click()
  await expect(page.getByRole("main").getByRole("button", { name: /Cintura.*82,5 cm/ })).toBeVisible()
})

test("sesión propia: se monta por pasos, se guarda, se pone hoy y sale en Hoy", async ({ page }) => {
  await signUp(page)
  const nav = page.getByRole("navigation", { name: "Secciones" })
  await nav.getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: /^Sesiones/ }).click()
  const card = page.getByRole("main")
  await card.getByRole("button", { name: "Nueva sesión" }).click()
  const editor = page.getByRole("dialog", { name: "Nueva sesión" })
  await editor.getByRole("button", { name: "Guardar" }).click()  // sin nombre no se guarda, y dice por qué
  await expect(editor.getByRole("alert")).toHaveText("Ponle un nombre a la sesión (60 letras como mucho)")
  await editor.getByLabel("Nombre", { exact: true }).fill("Series de 3 minutos")
  await editor.getByLabel("Minutos").fill("15")
  await editor.getByRole("button", { name: "Añadir paso" }).click()
  const step = editor.locator(".routine-exercise").nth(1)
  await step.getByRole("group", { name: "Intensidad" }).getByRole("button", { name: /\(Z4\)/ }).click()
  await step.getByLabel("Minutos").fill("3")
  await step.getByLabel("Veces").fill("5")
  await step.getByLabel("Descanso (min)").fill("2")
  await expect(editor.getByText(/^Total: 40 min/)).toBeVisible()  // 15 + 5 × (3 + 2)
  await editor.getByRole("button", { name: "Guardar" }).click()
  await expect(page.getByRole("status")).toHaveText("Sesión guardada")
  await expect(card.getByRole("button", { name: /Series de 3 minutos · Carrera · 40 min · sin días fijos/ })).toBeVisible()

  await card.getByRole("button", { name: "Hacer Series de 3 minutos hoy" }).click()
  await nav.getByRole("button", { name: "Hoy" }).click()
  await expect(page.getByRole("heading", { name: "Series de 3 minutos" })).toBeVisible()
  await expect(page.getByText("Tu sesión")).toBeVisible()
  await page.reload()
  await expect(page.getByRole("heading", { name: "Series de 3 minutos" })).toBeVisible()  // sigue ahí al recargar
})

test("el Calendario enseña el plan entero, semana a semana", async ({ page }) => {
  await signUp(page)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Calendario" }).click()
  await expect(page.getByRole("button", { name: /^El plan entero.*Previsión de 12 semanas$/s })).toBeVisible()
  await page.getByRole("button", { name: /^El plan entero/ }).click()
  // En su pantalla, /calendario/plan (decisión del director, 2026-12-05)
  await expect(page.getByRole("heading", { level: 1, name: "El plan entero" })).toBeVisible()
  const plan = page.getByRole("main")
  await expect(plan.getByText(/^Previsión de 12 semanas si cumples lo planificado/)).toBeVisible()
  await expect(plan.getByText("Esta semana")).toBeVisible()
  await expect(plan.getByText("Semana 1 de subida", { exact: false }).first()).toBeVisible()
  await expect(plan.getByText(/Semana de descarga \(más suave\)/).first()).toBeVisible()
  await expect(plan.getByText(/^Semana del \d+ de [a-z]+/)).toHaveCount(11)  // las 11 que siguen a esta
})

test("actividad propia: se importa un FIT, se apunta al material, sale su detalle y da medallas", async ({ page }) => {
  await signUp(page)
  const nav = page.getByRole("navigation", { name: "Secciones" })
  // Antes, una bici en Perfil: la actividad se le apuntará a ella
  await nav.getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: /^Zapatillas y bicis/ }).click()  // su propia pantalla
  const gear = page.getByRole("main")
  await gear.getByRole("button", { name: "Añadir zapatillas o bici" }).click()
  await gear.getByLabel("Nombre").fill("Bici de carretera")
  await gear.getByRole("group", { name: "Qué es" }).getByRole("button", { name: "Bici" }).click()
  await gear.getByLabel("Cuenta las actividades desde").fill("2026-10-01")
  await gear.getByLabel("Kilómetros que ya llevaba").fill("1000")
  await gear.getByRole("button", { name: "Guardar" }).click()
  await expect(page.getByRole("status")).toHaveText("Material guardado")
  await expect(gear.getByText("1000 km")).toBeVisible()

  // El archivo es sintético (e2e/fixtures): 10 min de bici a 210 W y 140 ppm, 4,8 km, escrito con otra librería
  await nav.getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: "Importar actividad" }).click()  // abre «Actividades», con el botón de importar
  const activities = page.getByRole("main")
  await activities.getByLabel("Archivo de actividad").setInputFiles("e2e/fixtures/salida.fit")
  await expect(page.getByRole("status")).toHaveText("Actividad importada")
  const detail = page.getByRole("main")  // el detalle es su pantalla, con su dirección
  await expect(page.getByRole("heading", { level: 1, name: "Bici" })).toBeVisible()
  await expect(detail.getByText("4,80 km")).toBeVisible()
  await expect(detail.getByText("210 W").first()).toBeVisible()
  await expect(detail.getByText("140 ppm").first()).toBeVisible()
  await expect(detail.getByRole("img", { name: /^Recorrido/ })).toBeVisible()
  // El FIT es constante: la potencia se escribe en vez de dibujar una línea plana (R7 P10)
  await expect(detail.getByText("210 W todo el rato")).toBeVisible()
  // «Tiempo en zonas» por filas, con el nombre llano de cada zona (R7 P7)
  await expect(detail.getByText(/^(Muy suave|Cómodo|Algo exigente|Fuerte|Muy fuerte|Máximo) · Z\d$/).first()).toBeVisible()
  await expect(detail.getByText("Material: Bici de carretera")).toBeVisible()
  await detail.getByRole("button", { name: "Volver", exact: true }).click()
  await expect(activities.getByRole("button", { name: /Bici.*4,8 km/ })).toBeVisible()

  // Un archivo que no es FIT se rechaza con su motivo
  await activities.getByLabel("Archivo de actividad").setInputFiles({ name: "nota.fit", mimeType: "application/octet-stream", buffer: Buffer.from("esto no es un FIT, es texto") })
  await expect(page.getByRole("status")).toHaveText("No se ha podido leer el archivo. Brivel importa actividades en FIT, GPX o TCX: expórtala en uno de esos formatos desde tu reloj o app.")

  // Progreso: sin reloj, la actividad propia ya da datos, su curva de potencia y la primera medalla
  await nav.getByRole("button", { name: "Progreso" }).click()
  // Las barras de la semana con su frase, no una gráfica muda (R7 P5)
  await page.getByRole("strong").filter({ hasText: "Minutos por semana" }).click()
  await expect(page.getByRole("img", { name: /semanas llegan a los 150 min que recomienda la OMS\. Esta semana llevas \d+ min/ })).toBeVisible()
  await page.locator("button.row-button", { hasText: /^Medallas/ }).click()  // su pantalla
  const badges = page.getByRole("region", { name: "Medallas" })
  await expect(badges.getByRole("button", { name: /Primer paso/ })).toBeVisible()
  await expect(badges.getByText(/Nivel 1 · 1 punto/)).toBeVisible()
  await page.getByRole("button", { name: "Volver a Progreso" }).click()
  for (const fold of ["Curvas de ritmo y potencia", "Actividades recientes"]) await openFold(page, fold)
  const curve = page.locator("section.module", { hasText: "Curva de potencia (bici)" })
  await expect(curve.getByRole("row", { name: /5 min.*210 W.*210 W/ })).toBeVisible()
  await page.locator("section.module", { hasText: "Tus últimos entrenamientos" }).getByRole("button", { name: /Bici/ }).first().click()
  await page.getByRole("button", { name: "Ver la actividad" }).click()
  await expect(page.getByRole("heading", { level: 1, name: "Bici" })).toBeVisible()
  await page.getByRole("button", { name: "Volver", exact: true }).click()

  // Perfil: los 4,8 km se sumaron a la bici, y siguen tras recargar
  await page.reload()
  await nav.getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: /^Zapatillas y bicis/ }).click()  // su propia pantalla
  await expect(page.getByRole("main").getByText("1005 km")).toBeVisible()
  expect(errors).toEqual([])
})

test("con una carrera de objetivo se añade una preparatoria, como en las apps", async ({ page }) => {
  await page.clock.install({ time: new Date("2026-11-16T10:00:00") })
  await page.goto("/")
  await page.getByRole("button", { name: "Empezar" }).click()
  await page.getByRole("radio", { name: /Preparar una carrera/ }).click()
  // Pregunta dentro de su tarjeta, antes de la siguiente (Gabriel, 2026-12-31), y la coma no se borra al teclearla
  const nombre = page.getByLabel("Nombre de la carrera")
  expect((await nombre.boundingBox())!.y).toBeLessThan((await page.getByRole("radio", { name: /Cardio y salud/ }).boundingBox())!.y)
  await page.getByLabel(/^Distancia en km/).pressSequentially("42,2")
  await expect(page.getByLabel(/^Distancia en km/)).toHaveValue("42,2")
  await nombre.fill("Maratón de Valencia")
  await page.getByLabel("Fecha").fill("2027-03-14")
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("radio", { name: /Gimnasio/ }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("radio", { name: /A menudo/ }).click()
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("textbox", { name: "Año de nacimiento" }).fill("1990")
  await page.getByRole("button", { name: "Siguiente" }).click()
  await page.getByRole("checkbox", { name: /Lo he leído/ }).check()
  await page.getByRole("button", { name: "Ver mi plan" }).click()
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Perfil" }).click()
  await page.getByRole("button", { name: /^Objetivo/ }).click()  // las preparatorias, con el objetivo
  await page.getByText("Otras carreras antes de Maratón de Valencia").click()
  await page.getByRole("button", { name: "Añadir otra carrera" }).click()
  await page.getByLabel("Nombre de la carrera").fill("Media de Santa Pola")
  await page.getByLabel("Fecha").fill("2027-01-24")
  await page.getByRole("radio", { name: "Importante" }).click()
  await page.getByRole("button", { name: "Añadir", exact: true }).click()
  await expect(page.getByText("Media de Santa Pola")).toBeVisible()
  await expect(page.getByText("Domingo 24 de enero · importante")).toBeVisible()
})

test("Hoy a gusto: se añade un widget eligiendo su tamaño, cambia de tamaño desde su menú, se ordena y se quita", async ({ page }) => {
  await signUp(page)
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  const sheet = page.getByRole("dialog", { name: "Añadir a Hoy" })
  await sheet.getByRole("button", { name: /^Variabilidad del pulso/ }).click()
  await sheet.getByRole("button", { name: /Medio · dos por fila/ }).click()
  const hrv = page.getByRole("region", { name: "Variabilidad del pulso" })
  await expect(hrv).toContainText("Conecta intervals.icu para verlo aquí")  // lo que esta plataforma puede conectar (R8 §P8)
  await expect(hrv).not.toHaveClass(/wide/)
  await hrv.getByRole("button", { name: "Opciones de Variabilidad del pulso" }).click()
  await page.getByRole("menuitemradio", { name: /Ancho/ }).click()
  await expect(hrv).toHaveClass(/wide/)
  // Ordenar, en «Editar Hoy»: sube por encima de la semana
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  await page.getByRole("button", { name: "Subir Variabilidad del pulso" }).click()
  await page.getByRole("button", { name: "Listo" }).click()
  await expect(page.locator(".widget h3")).toHaveText(["Variabilidad del pulso", "Esta semana"])
  await page.reload()
  await expect(page.locator(".widget h3")).toHaveText(["Variabilidad del pulso", "Esta semana"])  // se queda en este navegador
  await page.getByRole("button", { name: "Opciones de Variabilidad del pulso" }).click()
  await page.getByRole("menuitem", { name: "Quitar de Hoy" }).click()
  await expect(page.locator(".widget h3")).toHaveText(["Esta semana"])
})

test("Los vacíos de los widgets se pulsan y llevan a donde se arreglan: el peso, a «Tus medidas» en un toque", async ({ page }) => {
  await signUp(page)
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  const sheet = page.getByRole("dialog", { name: "Añadir a Hoy" })
  await sheet.getByRole("button", { name: /^Peso/ }).click()
  await sheet.getByRole("button", { name: /Medio · dos por fila/ }).click()
  const weight = page.getByRole("region", { name: "Peso" })
  await expect(weight).not.toContainText("en Progreso")
  await weight.getByRole("button", { name: "Apunta tu peso" }).click()  // un toque, no tres
  await expect(page.getByRole("heading", { name: "Tus medidas" })).toBeVisible()
  await page.goBack()
  // El del reloj abre su conexión: en la web, Garmin
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  await page.getByRole("dialog", { name: "Añadir a Hoy" }).getByRole("button", { name: /^Sueño/ }).click()
  await page.getByRole("button", { name: /Medio · dos por fila/ }).click()
  await page.getByRole("region", { name: "Sueño" }).getByRole("button", { name: "Conecta intervals.icu para verlo aquí" }).click()
  await expect(page).toHaveURL(/ajustes\/garmin/)
})
