import { expect, type Page } from "@playwright/test"
import { gpx } from "./gpx"

// La actividad que se importa para ver su detalle: su id lleva la hora local del navegador, que es la de esta máquina
const SALIDA = new Date("2026-11-15T07:00:00Z")
const p2 = (n: number) => String(n).padStart(2, "0")
const ID_ACTIVIDAD = `own-${SALIDA.getFullYear()}-${p2(SALIDA.getMonth() + 1)}-${p2(SALIDA.getDate())}T${p2(SALIDA.getHours())}:${p2(SALIDA.getMinutes())}:${p2(SALIDA.getSeconds())}`
const RUTA_ACTIVIDAD = `/entrenar/actividades/${encodeURIComponent(ID_ACTIVIDAD)}`

// Mapa de funciones de la web: cada pantalla con el nombre que se le da al hablar, el archivo que la pinta, su dirección
// y cómo llegar a ella. Lo usan `verificar.spec.ts` (capturas y revisión de cada pantalla en varios anchos),
// `rutas.spec.ts` (cada pantalla abierta por su dirección) y quien hable de la app: «la pantalla de Medallas» es
// `progreso-medallas` en `Progress.tsx`, en /progreso/medallas.
// Pantalla nueva o que cambia de sitio: se añade o se corrige aquí; si no, la verificación falla al no encontrarla.

export type Pantalla = {
  id: string
  nombre: string
  archivo: string
  /** Su dirección (src/ruta.ts): abrirla en una pestaña nueva lleva a esta pantalla. */
  ruta: string
  /** Comprueba que se ve la pantalla. */
  ver: (page: Page) => Promise<void>
  /** Llega desde una página recién cargada, tocando como lo haría una persona, y comprueba que se ve la pantalla. */
  llegar: (page: Page) => Promise<void>
}

const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()
const titulo = (page: Page, texto: string) =>
  expect(page.getByRole("heading", { level: 1, name: texto, exact: true })).toBeVisible()
// Una subpantalla: pantalla propia con su h1 por debajo de 900 px; a partir de ahí (T8.2) va a la derecha, en un aside con su nombre
const subtitulo = (page: Page, texto: string) => (page.viewportSize()?.width ?? 0) >= 900
  ? expect(page.getByRole("complementary", { name: texto, exact: true }).getByRole("heading", { level: 2, name: texto, exact: true })).toBeVisible()
  : titulo(page, texto)
// Por la clase y no por el nombre: desde T5 las teselas de Progreso también son botones y «Medallas» salía dos veces
const fila = (page: Page, texto: string) => page.locator("button.row-button", { hasText: new RegExp(`^${texto}`) }).click()
const ajustes = async (page: Page) => { await seccion(page, "Perfil"); await page.getByRole("button", { name: "Ajustes" }).click() }

/** Una pantalla: `tocar` la abre desde una página recién cargada y `ver` comprueba que está. */
const pantalla = (id: string, nombre: string, archivo: string, ruta: string, ver: (p: Page) => Promise<void>,
  tocar: (p: Page) => Promise<unknown> = async () => {}): Pantalla =>
  ({ id, nombre, archivo, ruta, ver, llegar: async (p) => { await tocar(p); await ver(p) } })

/** Antes del alta: lo que ve quien llega sin datos. */
export const ANTES: Pantalla[] = [
  pantalla("portada", "Portada", "Landing.tsx", "/", (p) => titulo(p, "El sistema operativo de tu cuerpo")),
  pantalla("iniciar-sesion", "Iniciar sesión", "App.tsx", "/iniciar-sesion", (p) => titulo(p, "Iniciar sesión"),
    (p) => p.getByRole("button", { name: "Iniciar sesión" }).click()),
  pantalla("bienvenida", "Bienvenida (primera pregunta)", "Onboarding.tsx", "/bienvenida",
    (p) => expect(p.getByRole("radio").first()).toBeVisible(), (p) => p.getByRole("button", { name: "Empezar" }).click()),
]

/** Después del alta (ver `alta.ts`), que es un lunes con fuerza. */
export const DESPUES: Pantalla[] = [
  pantalla("hoy", "Hoy", "Today.tsx, Widgets.tsx", "/hoy", (p) => titulo(p, "Hoy")),
  // En el ordenador (≥ 900 px) va a la derecha de Hoy; en el móvil, en su pantalla tras «Detalles»
  pantalla("hoy-detalle", "Detalle de la sesión de hoy", "Today.tsx", "/hoy/sesion/strength",
    (p) => (p.viewportSize()?.width ?? 0) >= 900
      ? expect(p.getByRole("complementary", { name: "Detalle de la sesión" })).toBeVisible()
      : expect(p.getByRole("button", { name: "Volver a Hoy" })).toBeVisible(),
    (p) => p.getByRole("button", { name: "Detalles" }).first().click()),
  pantalla("hoy-editar", "Editar Hoy", "Today.tsx, Widgets.tsx", "/hoy/editar", (p) => expect(p.getByRole("button", { name: "Listo" })).toBeVisible(),
    async (p) => { await p.goto("/hoy"); await p.getByRole("button", { name: "Editar", exact: true }).click() }),
  pantalla("calendario", "Calendario", "Calendar.tsx", "/calendario",
    (p) => expect(p.getByRole("button", { name: "Mes siguiente" })).toBeVisible(), (p) => seccion(p, "Calendario")),
  pantalla("calendario-plan", "Calendario → El plan entero", "Calendar.tsx", "/calendario/plan", (p) => titulo(p, "El plan entero"),
    async (p) => { await seccion(p, "Calendario"); await p.getByRole("button", { name: /^El plan entero/ }).click() }),
  pantalla("entrenar", "Entrenar", "Train.tsx", "/entrenar", (p) => titulo(p, "Entrenar"), (p) => seccion(p, "Entrenar")),
  ...([["sesiones", "Sesiones"], ["rutinas", "Rutinas de fuerza"], ["actividades", "Actividades"], ["biblioteca", "Biblioteca de ejercicios"]] as const)
    .map(([id, nombre]) => pantalla(`entrenar-${id}`, `Entrenar → ${nombre}`, "Train.tsx", `/entrenar/${id}`, (p) => subtitulo(p, nombre),
      async (p) => { await seccion(p, "Entrenar"); await fila(p, nombre) })),
  pantalla("progreso", "Progreso", "Progress.tsx", "/progreso", (p) => titulo(p, "Progreso"), (p) => seccion(p, "Progreso")),
  ...([["medallas", "Medallas"], ["medidas", "Tus medidas"]] as const)
    .map(([id, nombre]) => pantalla(`progreso-${id}`, `Progreso → ${nombre}`, "Progress.tsx", `/progreso/${id}`, (p) => subtitulo(p, nombre),
      async (p) => { await seccion(p, "Progreso"); await fila(p, nombre) })),
  // Adonde llevan los widgets de Hoy con datos (R3a P2): Progreso con «Tu cuerpo» y la métrica abiertos, o con «Carga y
  // frescura»; sin datos del reloj (el alta) es Progreso sin más. Solo se llega desde un widget con datos: aquí, por la dirección
  ...([["cuerpo", "/progreso/cuerpo/sleep", "Tu cuerpo, con el sueño abierto"], ["carga", "/progreso/carga", "Carga y frescura"]] as const)
    .map(([id, ruta, nombre]) => pantalla(`progreso-${id}`, `Progreso → ${nombre}`, "Progress.tsx", ruta, (p) => titulo(p, "Progreso"),
      (p) => p.goto(ruta))),
  pantalla("perfil", "Perfil", "Profile.tsx", "/perfil", (p) => titulo(p, "Perfil"), (p) => seccion(p, "Perfil")),
  // El objetivo vive en Perfil; la línea del objetivo en Hoy lleva allí (decisión 7 de Gabriel, 2026-12-09)
  ...([["semana", "Tu semana"], ["objetivo", "Objetivo"], ["material", "Zapatillas y bicis"]] as const)
    .map(([id, nombre]) => pantalla(`perfil-${id}`, `Perfil → ${nombre}`, "Profile.tsx", `/perfil/${id}`, (p) => subtitulo(p, nombre),
      async (p) => { await seccion(p, "Perfil"); await fila(p, nombre) })),
  pantalla("ajustes", "Ajustes (la rueda de Perfil)", "Profile.tsx", "/perfil/ajustes", (p) => titulo(p, "Ajustes"), ajustes),
  ...([["garmin", "garmin", "Garmin Connect™"], ["intervals", "intervals", "intervals.icu"], ["dispositivos", "dispositivos", "Otros dispositivos"],
    ["aviso", "aviso-de-salud", "Aviso de salud"], ["sobre-brivel", "sobre-brivel", "Sobre Brivel", "Privacidad, términos y código"]] as const)
    .map(([id, ruta, nombre, fila = nombre]) => pantalla(`ajustes-${id}`, `Ajustes → ${nombre}`, "Profile.tsx, Garmin.tsx, Intervals.tsx, Sync.tsx",
      `/perfil/ajustes/${ruta}`, (p) => subtitulo(p, nombre),
      async (p) => { await ajustes(p); await p.locator("button.settings-row", { hasText: fila }).click() })),
  pantalla("no-encontrado", "No encontrado (dirección que no existe)", "App.tsx", "/no-existe", (p) => titulo(p, "No encontrado"),
    (p) => p.goto("/no-existe")),
  // Una actividad importada, con su detalle (tanda «Actividades»); detrás de las demás: añade una a Progreso y Hoy
  pantalla("entrenar-actividad", "Entrenar → Actividades → una actividad (detalle)", "Activities.tsx", RUTA_ACTIVIDAD,
    (p) => expect(p.getByRole("heading", { level: 1, name: "Carrera", exact: true })).toBeVisible(),
    async (p) => {
      await seccion(p, "Entrenar"); await fila(p, "Actividades")
      await p.getByLabel("Archivo de actividad").setInputFiles({ name: "carrera.gpx", mimeType: "application/gpx+xml", buffer: gpx("running", SALIDA.toISOString().replace(".000", ""), 40) })
    }),
  // Su recorrido a pantalla completa, con el cursor (AC-3, decisión B de Gabriel del 2026-12-16)
  pantalla("entrenar-actividad-recorrido", "Entrenar → Actividades → una actividad → Recorrido (pantalla completa)", "Activities.tsx, Recorrido.tsx", `${RUTA_ACTIVIDAD}/recorrido`,
    (p) => expect(p.getByRole("heading", { level: 1, name: "Recorrido · Carrera", exact: true })).toBeVisible(),
    async (p) => {
      await p.goto("/hoy")  // el detalle de antes va sin las secciones
      await seccion(p, "Entrenar"); await fila(p, "Actividades")
      await p.getByLabel("Archivo de actividad").setInputFiles({ name: "carrera.gpx", mimeType: "application/gpx+xml", buffer: gpx("running", SALIDA.toISOString().replace(".000", ""), 40) })
      await p.getByRole("button", { name: "Ampliar el recorrido", exact: true }).click()
    }),
  // Al final: empezar un entreno cambia Entrenar («Seguir con la fuerza») para lo que venga detrás
  // Con un ejercicio ya añadido, para ver la serie: las cifras a un metro y la barra de acción (decisión 1 de Gabriel)
  pantalla("fuerza-sin-rutina", "Sesión de fuerza (Fuerza sin rutina, con la serie)", "Strength.tsx", "/entrenar/fuerza/2026-11-16",
    (p) => titulo(p, "Fuerza sin rutina"),
    async (p) => {
      await p.goto("/hoy")  // el detalle de la actividad, de antes, va sin las secciones
      await seccion(p, "Entrenar"); await p.getByRole("button", { name: "Entrenar sin rutina" }).click()
      await p.getByRole("button", { name: "Añadir ejercicio" }).click()
      const lista = p.getByRole("dialog", { name: "Añadir ejercicio" })
      await lista.getByLabel("Buscar").fill("Sentadilla con barra")
      // Con el teclado: al 200 % a 320 px, el texto de la opción se sale de su botón y tapa el clic (pendiente de Library.tsx)
      await lista.getByRole("button", { name: /^Sentadilla con barra [A-Z]/ }).press("Enter")
      await expect(p.getByRole("button", { name: "Serie hecha" })).toBeVisible()
    }),
  // Como la sesión de fuerza, va sin las secciones: detrás de ella, y empezando en Hoy (R3c P1)
  pantalla("perfil-objetivo-cambiar", "Perfil → Objetivo → Cambiar objetivo", "Onboarding.tsx, App.tsx", "/perfil/objetivo/cambiar",
    (p) => titulo(p, "¿Cómo quieres usar Brivel?"),
    async (p) => { await p.goto("/hoy"); await seccion(p, "Perfil"); await fila(p, "Objetivo"); await p.getByRole("button", { name: "Cambiar objetivo" }).click() }),
  // El editor de rutina, a pantalla completa con su dirección y sin las secciones (decisión 6 del director, R3b C3)
  pantalla("entrenar-rutinas-editor", "Entrenar → Rutinas → Nueva rutina (editor)", "Routines.tsx", "/entrenar/rutinas/nueva",
    (p) => titulo(p, "Nueva rutina"),
    async (p) => { await p.goto("/hoy"); await seccion(p, "Entrenar"); await fila(p, "Rutinas de fuerza"); await p.getByRole("button", { name: "Nueva rutina" }).click() }),
]

/** Hojas que se abren encima de una pantalla: sin dirección propia, solo las mira verificar.spec.ts. */
export const HOJAS: Pantalla[] = [
  pantalla("fuerza-ya-hecha", "Hoy → Ya la he hecho (lista)", "StrengthFlow.tsx", "/hoy",
    (p) => expect(p.getByRole("button", { name: "Guardar tal cual" })).toBeVisible(),
    async (p) => { await p.goto("/hoy"); await p.getByRole("button", { name: "Ya la he hecho" }).first().click(); await p.getByRole("listitem").getByRole("button", { expanded: false }).first().click() }),
]
