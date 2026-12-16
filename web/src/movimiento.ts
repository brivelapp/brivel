// Transiciones entre pantallas con View Transitions, como mejora progresiva sobre el enrutado (src/ruta.ts). Es el ÚNICO
// sitio de TypeScript que mira «reducir movimiento»: lo hace leyendo --motion-medium, que styles.css pone a 0 con
// `prefers-reduced-motion: reduce`. Un navegador sin View Transitions, o con el ajuste, cambia de pantalla de golpe.
import { flushSync } from "react-dom"

/** Dirección del empuje: hacia dentro, hacia atrás, o desde abajo (la sesión de fuerza, que ocupa la pantalla). */
type Direccion = "adelante" | "atras" | "arriba"

const profundidad = (ruta: string) => ruta.split("/").filter(Boolean).length
const fuerza = (ruta: string) => ruta.startsWith("/entrenar/fuerza/")
const seccion = (ruta: string) => ruta.split("/")[1] ?? ""

/** Cómo se va de `de` a `a`, o null si no se anima: entre pestañas no (R4 §3.3), ni «Editar Hoy», que es un modo de Hoy. */
export function direccion(de: string, a: string): Direccion | null {
  if (de === a || de.endsWith("/editar") || a.endsWith("/editar")) return null
  if (fuerza(de) !== fuerza(a)) return "arriba"
  if (seccion(de) !== seccion(a)) return null
  return profundidad(a) >= profundidad(de) ? "adelante" : "atras"
}

/** Lo que dura el empuje, de --motion-medium (0 con «reducir movimiento»). */
function duracion() {
  const v = getComputedStyle(document.documentElement).getPropertyValue("--motion-medium").trim()
  return v.endsWith("ms") ? parseFloat(v) : v.endsWith("s") ? parseFloat(v) * 1000 : 0
}

/** Ejecuta `cambio` (que pinta la pantalla nueva) con la transición del navegador si la hay y si hay movimiento. */
export function conTransicion(de: string, a: string, cambio: () => void) {
  const dir = direccion(de, a)
  if (!dir || !document.startViewTransition || duracion() === 0) return cambio()
  document.documentElement.dataset.transicion = dir
  const t = document.startViewTransition(() => flushSync(cambio))
  t.ready.catch(() => {})  // sin esto, saltarla (abajo) deja un «AbortError» sin atender en la consola
  t.finished
    .finally(() => delete document.documentElement.dataset.transicion)
    .catch(() => {})  // otra navegación empezó antes de acabar: la transición se salta («AbortError»), no es un fallo
}
