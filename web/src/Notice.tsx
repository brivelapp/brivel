// El aviso común de la web (UX T2; decisión 1 del director del 2026-12-05, R4 P-01): uno solo para todo lo que se dice
// tras una acción. Dura 10 s con acción y 4 s sin ella; no se va mientras el foco o el puntero estén dentro; el lector de
// pantalla lo lee (role="status", WCAG 4.1.3) y toda acción que lleva («Deshacer») tiene además su camino fijo en la
// pantalla, sin límite de tiempo (WCAG 2.2.1). Como es la misma región siempre, vacía no se ve pero sigue escuchando.
import { useEffect, useRef } from "react"

export type NoticeData = { text: string; action?: { label: string; run: () => void } }

/** Cuánto dura a la vista, sin el foco ni el puntero dentro. */
export const NOTICE_MS = { action: 10_000, plain: 4_000 }

export function Notice({ notice, close }: { notice: NoticeData | null; close: () => void }) {
  const box = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const el = box.current
    if (!notice || !el) return
    // El puntero cuenta si se mueve dentro: no uno que ya estaba ahí al salir el aviso, ni un dedo (el «:hover» se queda pegado)
    let pointer = false
    const held = () => pointer || el.contains(document.activeElement)
    let timer = 0
    const start = () => {
      clearTimeout(timer)
      timer = window.setTimeout(() => { if (!held()) close() }, notice.action ? NOTICE_MS.action : NOTICE_MS.plain)
    }
    const move = (e: PointerEvent) => { if (e.pointerType !== "touch") pointer = true }
    const leave = () => { pointer = false; start() }
    start()
    // Si se cumple el tiempo con el foco o el puntero dentro, se queda; al salir, vuelve a contar entero
    el.addEventListener("pointermove", move)
    el.addEventListener("pointerleave", leave)
    el.addEventListener("focusout", start)
    return () => {
      clearTimeout(timer)
      el.removeEventListener("pointermove", move)
      el.removeEventListener("pointerleave", leave)
      el.removeEventListener("focusout", start)
    }
  }, [notice, close])
  return (
    <div className={notice ? "notice on" : "notice"} ref={box}>
      <p role="status">{notice?.text}</p>
      {notice?.action && <button className="notice-action" onClick={notice.action.run}>{notice.action.label}</button>}
    </div>
  )
}

const FOCUSABLE = "a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), summary, [tabindex]:not([tabindex='-1'])"

/**
 * El elemento con el foco y lo que se puede enfocar detrás de él, en orden. Si al tocarlo desaparece («La he hecho»,
 * «Quitar de Hoy»), el foco pasa al primero que siga en la pantalla, no al principio de la página (R4 P-08, R9).
 */
export function successors(el: Element | null): Element[] {
  if (!el || el === document.body) return []
  const after = [...document.querySelectorAll(FOCUSABLE)]
    .filter((e) => !e.closest(".notice") && el.compareDocumentPosition(e) & Node.DOCUMENT_POSITION_FOLLOWING)
  return [el, ...after]
}

/** Tras pintar: si lo pulsado (`list[0]`) ya no está y el foco se quedó en la página, al primero de `list` que siga visible. */
export function refocus(list: Element[] | null) {
  if (!list?.length || list[0].isConnected || (document.activeElement && document.activeElement !== document.body)) return
  const next = list.find((e) => e.isConnected && e.getClientRects().length > 0)
  if (next instanceof HTMLElement) next.focus()
}
