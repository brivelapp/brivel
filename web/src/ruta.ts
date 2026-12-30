// Rutas de la web con la History API, sin dependencias (esquema de R2, auditoría UX del 2026-12-03 §5): cada pantalla
// tiene su dirección, el atrás y el adelante del navegador no sacan de Brivel y recargar deja en la misma pantalla. Al ir
// a otra pantalla se apunta lo que se deja (desplazamiento, pliegues abiertos y foco) y al volver se recupera (R4 P-05).
// Las direcciones de cada pantalla, en web/e2e/mapa.ts. El servidor sirve la app en cualquier dirección que no sea un
// archivo ni /api (server/wrangler.jsonc, not_found_handling).
import { useSyncExternalStore } from "react"
import { conTransicion } from "./movimiento"

/** Las direcciones que existen; cualquier otra es «No encontrado». */
const RUTAS = new RegExp(`^/(${[
  "", "bienvenida", "iniciar-sesion",
  "hoy", "hoy/sesion/[a-z_]+", "hoy/editar",  // «Editar Hoy» (d2): el atrás del navegador sale del modo, no de la app
  "calendario", "calendario/plan", "calendario/\\d{4}-\\d{2}-\\d{2}",
  "entrenar", "entrenar/(sesiones|rutinas|actividades|biblioteca)", "entrenar/fuerza/\\d{4}-\\d{2}-\\d{2}",
  // El editor de rutina, nueva o la de ese id (decisión 6 del director)
  "entrenar/rutinas/[a-z0-9]+",
  // El detalle de una actividad hecha (la abren Calendario, Hoy, Progreso y Entrenar)
  "entrenar/actividades/[^/]+", "entrenar/actividades/[^/]+/recorrido",  // y su recorrido a pantalla completa (AC-3)
  // «Tu cuerpo» con una métrica abierta y «Carga y frescura»: adonde llevan los widgets de Hoy (R3a P2, R2 §4)
  "progreso", "progreso/(medallas|medidas|carga|cuerpo)", "progreso/cuerpo/[A-Za-z]+",
  // El objetivo vive en Perfil, con enlace desde Hoy (decisión 7 de Gabriel, 2026-12-09); cambiarlo, su pregunta encima (R3c P1)
  "perfil", "perfil/(semana|objetivo|material|ajustes)", "perfil/objetivo/cambiar", "perfil/ajustes/(garmin|intervals|dispositivos|aviso-de-salud|sobre-brivel)",
].join("|")})$`)
// Una fecha que no existe (2026-02-30) rompería el núcleo al pintar: también es «No encontrado»
const fechaValida = (f: string) => { const d = new Date(`${f}T00:00:00Z`); return !isNaN(d.getTime()) && d.toISOString().startsWith(f) }
export const existe = (ruta: string) => RUTAS.test(ruta) && (ruta.match(/\d{4}-\d{2}-\d{2}/g) ?? []).every(fechaValida)

// Vueltas de fuera, a su página de Ajustes: de Garmin (/#garmin=código, la pone su relevo; GarminCard ve el #garmin y termina
// la conexión, UX-R02-002) y de intervals.icu (/intervals?code=…; el código no se queda en el historial y App lo canjea)
export const vueltaGarmin = location.hash.startsWith("#garmin=")
let intervals = location.pathname === "/intervals" ? location.href : null
if (vueltaGarmin) history.replaceState(null, "", "/perfil/ajustes/garmin" + location.hash)
else if (intervals) history.replaceState(null, "", "/perfil/ajustes/intervals")
/** La dirección de vuelta de intervals.icu, una sola vez. */
export const vueltaIntervals = () => { const v = intervals; intervals = null; return v }

/** Lo que se deja al ir a otra pantalla, guardado en su entrada del historial. */
type Foto = { y: number; pliegues: boolean[]; foco: number }
history.scrollRestoration = "manual"  // el desplazamiento lo pone `llegar`
const TITULO = document.title
const oyentes = new Set<() => void>()
let actual = location.pathname  // la pantalla que se ve: de dónde se viene al cambiar
const avisar = () => { oyentes.forEach((f) => f()); actual = location.pathname }
let llegada: "nueva" | Partial<Foto> | null = null
// Atrás y adelante del navegador con la misma transición que «‹» (movimiento.ts, mejora progresiva)
addEventListener("popstate", () => { llegada = history.state ?? {}; conTransicion(actual, location.pathname, avisar) })

const suscribir = (f: () => void) => { oyentes.add(f); return () => { oyentes.delete(f) } }
/** La dirección actual; vuelve a pintar al cambiar. */
export const useRuta = () => useSyncExternalStore(suscribir, () => location.pathname)

const enfocables = () => [...document.querySelectorAll<HTMLElement>("main :is(button, a[href], summary, input, select, textarea)")]

/** La dirección del detalle de una actividad: Calendario, Hoy, Progreso y Entrenar abren la misma. */
export const rutaActividad = (id: string) => `/entrenar/actividades/${encodeURIComponent(id)}`

/** Va a otra pantalla, que empieza arriba con el foco en su título. Tocar la sección en la que ya estás sube arriba. */
export function ir(ruta: string, reemplazar = false) {
  if (ruta === location.pathname) return void scrollTo(0, 0)
  if (reemplazar) history.replaceState({ desde: history.state?.desde }, "", ruta)
  else {
    const foto: Foto = { y: scrollY, pliegues: [...document.querySelectorAll<HTMLDetailsElement>("details.fold")].map((d) => d.open),
      foco: enfocables().indexOf(document.activeElement as HTMLElement) }
    history.replaceState({ ...history.state, ...foto }, "")
    history.pushState({ desde: location.pathname }, "", ruta)
  }
  llegada = "nueva"
  conTransicion(actual, ruta, avisar)
}

/** Cambia la dirección sin cambiar de pantalla (el día elegido, la sesión de la derecha en el ordenador) ni el historial. */
export function cambiar(ruta: string) {
  history.replaceState(history.state, "", ruta)
  avisar()
}

/** «‹»: si se llegó desde otra pantalla de Brivel, vuelve a ella, como el atrás del navegador; si no, va a `padre`. */
export const volver = (padre: string) => (history.state?.desde ? history.back() : ir(padre, true))

/** Tras pintar otra dirección (App): el título de la pestaña y, si cambió la pantalla, dónde empieza y el foco. */
export function llegar() {
  // En el ordenador, la subpantalla abierta a la derecha (Split) es la que da título y foco
  const encabezado = () => document.querySelector<HTMLElement>("main aside[data-detalle] > h2") ?? document.querySelector<HTMLElement>("main h1")
  const titulo = encabezado()?.textContent
  document.title = titulo ? `${titulo} · Brivel` : TITULO
  const l = llegada
  llegada = null
  if (l === "nueva") {
    scrollTo(0, 0)
    const h1 = encabezado()
    if (h1) { h1.tabIndex = -1; h1.focus({ preventScroll: true }) }  // el lector de pantalla anuncia la pantalla nueva
  } else if (l) {
    document.querySelectorAll<HTMLDetailsElement>("details.fold").forEach((d, i) => { if (l.pliegues?.[i]) d.open = true })
    enfocables()[l.foco ?? -1]?.focus({ preventScroll: true })
    scrollTo(0, l.y ?? 0)
  }
}
