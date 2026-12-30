// Hoy a gusto de cada uno (decidido el 2026-11-23), como TodayWidgets.kt y TodayWidgets.swift: la sesión va fija arriba
// (Today.tsx) y, debajo, widgets medios o anchos. Mantener pulsado, el clic derecho o «⋯» abren su menú: Medio, Ancho,
// Quitar de Hoy (opción B). «Añadir» enseña los dos tamaños antes de ponerlo (opción C). Tocar su título abre su sitio
// (R3a P2, R4 P-11: el gesto es un atajo, nunca el único camino), y el atrás vuelve a Hoy. Ordenar vive en «Editar Hoy»
// (d2, 2026-12-09): la dirección /hoy/editar, con arrastre, Subir y Bajar, tamaño dibujado, Quitar y teclado.
import { useEffect, useLayoutEffect, useRef, useState } from "react"
import type { WebApp } from "brivel-shared"
import type { TodayScreen, WidgetChoice, WidgetView } from "./types"
import { Icon, type Act } from "./Today"
import { ir } from "./ruta"
import { arrowDown, arrowUp, check, chevronRight, ellipsis } from "./icons"

const LONG_PRESS_MS = 500

/** La semana: puntos, minutos de cardio y fuerza hecha. Ancha lleva además los avisos. */
function Week({ screen, wide }: { screen: TodayScreen; wide: boolean }) {
  return (
    <>
      <ol className="week">
        {screen.weekDots.map((d) => (
          <li key={d.date} aria-label={`${d.letter}: ${d.done ? "hecho" : d.planned ? "planificado" : "libre"}`}>
            <span className={`dot${d.done ? " done" : ""}${d.isToday ? " today" : ""}`}>{d.planned && !d.done && <i />}</span>
            <span className="muted small" aria-hidden>{d.letter}</span>
          </li>
        ))}
      </ol>
      {/* Sin plan, la fuerza hecha frente a los 2 días; con plan, los minutos de cardio y la fuerza hecha */}
      {screen.noPlan
        ? <p className="muted">{screen.strengthDone} de 2 días de fuerza</p>
        : <p className="muted">Cardio {screen.weekDone} de {screen.weekTarget} min</p>}
      {screen.noPlan
        ? (screen.strengthDone >= 2 ? <p className="ok-text"><Icon src={check} size={18} />Cumples los 2 días de fuerza</p> : null)
        : <p className="muted">{screen.strengthLine}</p>}
      {wide && screen.warnings.map((w) => <p key={w} className="muted small-text">{w}</p>)}
      {wide && screen.info.map((t) => <p key={t} className="muted small-text">{t}</p>)}
      {!wide && screen.warnings.length > 0 && <p className="caution-text small-text">{screen.warnings.length === 1 ? "1 aviso" : `${screen.warnings.length} avisos`}: ábrelo en ancho</p>}
    </>
  )
}

/** Un dato con su valor grande, o cómo tenerlo si aún no hay. */
function Value({ w, go }: { w: WidgetView; go: boolean }) {
  // Sin dato, el texto es el botón que lo arregla: abre la conexión o «Tus medidas» (R8 §P8, UX-R02-012)
  if (w.value == null) return w.target && go
    ? <button className="text widget-empty" onClick={() => ir(w.target!)}>{w.empty}</button>
    : <p className="muted small-text">{w.empty}</p>
  return (
    <>
      <p><span className="mono widget-value">{w.value}</span>{w.unit && <span className="mono muted">&nbsp;{w.unit}</span>}</p>
      {w.detail && <p className="muted small-text">{w.detail}</p>}
    </>
  )
}

/** Menú de un widget: los dos tamaños dibujados y quitar. Al cerrarlo con una opción o con escape, el foco vuelve a «Opciones de …» (UX-R09-009). */
function Menu({ w, act, core, close }: { w: WidgetView; act: Act; core: WebApp; close: (volverFoco: boolean) => void }) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    ref.current?.querySelector("button")?.focus()
    const away = (e: Event) => { if (!ref.current?.contains(e.target as Node)) close(false) }
    const esc = (e: KeyboardEvent) => { if (e.key === "Escape") close(true) }
    document.addEventListener("pointerdown", away)
    document.addEventListener("keydown", esc)
    return () => { document.removeEventListener("pointerdown", away); document.removeEventListener("keydown", esc) }
  }, [close])
  const size = (wide: boolean) => { act(() => core.setWidgetWide(w.key, wide)); close(true) }
  return (
    <div className="widget-menu" role="menu" aria-label={`Opciones de ${w.title}`} ref={ref}>
      <button className="menu-item" role="menuitemradio" aria-checked={!w.wide} onClick={() => size(false)}><span className="shape half" />Medio{!w.wide && <span className="menu-tick"><Icon src={check} size={18} /></span>}</button>
      <button className="menu-item" role="menuitemradio" aria-checked={w.wide} onClick={() => size(true)}><span className="shape full" />Ancho{w.wide && <span className="menu-tick"><Icon src={check} size={18} /></span>}</button>
      <button className="menu-item danger" role="menuitem" onClick={() => { act(() => core.removeWidget(w.key)); close(false) }}>{core.widgetRemove}</button>
    </div>
  )
}

function Widget({ w, core, act, screen }: { w: WidgetView; core: WebApp; act: Act; screen: TodayScreen }) {
  const [menu, setMenu] = useState(false)
  const options = useRef<HTMLButtonElement>(null)
  const timer = useRef<number | undefined>(undefined)
  const pressed = useRef(false)  // el menú se abrió manteniendo pulsado: soltar no abre además el destino (crítica de R10w)
  const press = () => { pressed.current = false; timer.current = window.setTimeout(() => { pressed.current = true; setMenu(true) }, LONG_PRESS_MS) }
  const release = () => window.clearTimeout(timer.current)
  const open = () => { if (pressed.current) pressed.current = false; else if (w.target) ir(w.target) }
  const close = (volverFoco: boolean) => { setMenu(false); if (volverFoco) options.current?.focus() }
  return (
    <section className={`module widget${w.wide ? " wide" : ""}`} aria-label={w.title}
      onContextMenu={(e) => { e.preventDefault(); setMenu(true) }}
      onPointerDown={(e) => { if (e.pointerType !== "mouse") press() }} onPointerUp={release} onPointerLeave={release} onPointerCancel={release}>
      <div className="row">
        {/* Solo el título es el botón, con su chevron: dentro van «⋯» y el menú, y no se anidan controles (R9, R10i) */}
        <h3 className="grow">{w.target
          ? <button className="widget-title" onClick={open}>{w.title}<Icon src={chevronRight} size={18} /></button>
          : w.title}</h3>
        <button ref={options} className="icon-button" aria-label={`Opciones de ${w.title}`} aria-haspopup="menu" aria-expanded={menu} onClick={() => setMenu(!menu)}><Icon src={ellipsis} size={20} /></button>
      </div>
      {w.key === "week" ? <Week screen={screen} wide={w.wide} /> : <Value w={w} go />}
      {menu && <Menu w={w} act={act} core={core} close={close} />}
    </section>
  )
}

/** El asa de arrastrar: seis puntos, trazo de Lucide «grip-vertical» (ISC). */
const Grip = () => (
  <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <circle cx="9" cy="5" r="1" /><circle cx="9" cy="12" r="1" /><circle cx="9" cy="19" r="1" />
    <circle cx="15" cy="5" r="1" /><circle cx="15" cy="12" r="1" /><circle cx="15" cy="19" r="1" />
  </svg>
)

/** Qué botón recupera el foco tras pintar de nuevo: al subir o bajar, el widget cambia de sitio y el botón puede perderlo. */
type Foco = { key: string; boton: "grip" | "up" | "down" }
const OTRO = { grip: "grip", up: "down", down: "up" } as const

/** Un widget en «Editar Hoy»: asa para arrastrar, Subir y Bajar, tamaño dibujado y Quitar de Hoy. */
function EditWidget({ w, index, count, core, act, say, refoco, held, setHeld, drag }: {
  w: WidgetView; index: number; count: number; core: WebApp; act: Act; say: (t: string) => void
  refoco: { current: Foco | null }; held: string | null; setHeld: (k: string | null) => void
  drag: { start: (e: React.PointerEvent, key: string) => void; move: (e: React.PointerEvent) => void; end: (_e: React.PointerEvent, ok: boolean) => void; key: string | null }
}) {
  const origin = useRef(index)  // de dónde se cogió con el teclado, para que escape lo devuelva
  const move = (to: number, boton: Foco["boton"]) => {
    refoco.current = { key: w.key, boton }
    act(() => core.moveWidget(w.key, to))
    say(core.widgetPositionAnnouncement(w.key, to))
  }
  const onKey = (e: React.KeyboardEvent) => {
    const coger = e.key === " " || e.key === "Enter"
    if (held !== w.key) {
      if (coger) { e.preventDefault(); origin.current = index; setHeld(w.key); say(core.widgetPickedAnnouncement(w.key)) }
      return
    }
    if (coger) { e.preventDefault(); setHeld(null); say(core.widgetPositionAnnouncement(w.key, index)) }
    else if (e.key === "Escape") { e.preventDefault(); e.stopPropagation(); setHeld(null); refoco.current = { key: w.key, boton: "grip" }
      act(() => core.moveWidget(w.key, origin.current)); say(core.widgetMoveCancelled) }
    else if (e.key === "ArrowUp" || e.key === "ArrowLeft") { e.preventDefault(); if (index > 0) move(index - 1, "grip") }
    else if (e.key === "ArrowDown" || e.key === "ArrowRight") { e.preventDefault(); if (index < count - 1) move(index + 1, "grip") }
  }
  const size = (wide: boolean) => { if (wide !== w.wide) { act(() => core.setWidgetWide(w.key, wide)); say(`${w.title}: ${wide ? "ancho" : "medio"}`) } }
  return (
    <section className={`module widget editing-card${drag.key === w.key ? " dragging" : ""}${held === w.key ? " held" : ""}`} aria-label={w.title} data-key={w.key}>
      <div className="row">
        <button className="icon-button grip" data-edit={`${w.key}:grip`} aria-label={`Mover ${w.title}`} aria-pressed={held === w.key}
          aria-describedby="editar-ayuda" onKeyDown={onKey} onBlur={() => { if (held === w.key) setHeld(null) }}
          onPointerDown={(e) => drag.start(e, w.key)} onPointerMove={drag.move} onPointerUp={(e) => drag.end(e, true)} onPointerCancel={(e) => drag.end(e, false)}>
          <Grip />
        </button>
        <h3 className="grow">{w.title}</h3>
        <button className="icon-button" data-edit={`${w.key}:up`} aria-label={`Subir ${w.title}`} disabled={index === 0} onClick={() => move(index - 1, "up")}><Icon src={arrowUp} size={20} /></button>
        <button className="icon-button" data-edit={`${w.key}:down`} aria-label={`Bajar ${w.title}`} disabled={index === count - 1} onClick={() => move(index + 1, "down")}><Icon src={arrowDown} size={20} /></button>
      </div>
      <div className="row edit-tools">
        {/* El tamaño se ve dibujado, sin escribir «Medio» ni «Ancho» (decisión del 2026-11-23): el nombre es solo para el lector */}
        <div className="row tight" role="radiogroup" aria-label={`Tamaño de ${w.title}`}>
          <button className="icon-button size-pick" role="radio" aria-checked={!w.wide} aria-label="Medio" onClick={() => size(false)}><span className="shape half" /></button>
          <button className="icon-button size-pick" role="radio" aria-checked={w.wide} aria-label="Ancho" onClick={() => size(true)}><span className="shape full" /></button>
        </div>
        <span className="grow" />
        <button className="text danger" onClick={() => act(() => core.removeWidget(w.key))}>{core.widgetRemove}</button>
      </div>
    </section>
  )
}

/** Añadir a Hoy: la lista de los que faltan y, al tocar uno, sus dos tamaños para elegir. */
function AddWidget({ core, act, close }: { core: WebApp; act: Act; close: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const [picked, setPicked] = useState<WidgetChoice | null>(null)
  useEffect(() => { ref.current?.showModal() }, [])
  const choices: WidgetChoice[] = JSON.parse(core.widgetChoicesJson()).filter((c: WidgetChoice) => !c.inUse)
  const add = (wide: boolean) => { act(() => core.addWidget(picked!.key, wide), `${picked!.title}: añadido a Hoy`); close() }
  return (
    <dialog className="sheet" ref={ref} onClose={close} aria-label="Añadir a Hoy">
      <div className="row"><h2 className="grow">{picked ? picked.title : "Añadir a Hoy"}</h2><button className="secondary" onClick={close}>Cerrar</button></div>
      {picked ? (
        <div className="stack">
          <p className="muted">{picked.description}. Elige el tamaño:</p>
          <div className="size-previews">
            <button className="size-preview half" onClick={() => add(false)}><strong>{picked.title}</strong><span className="muted small-text">Medio · dos por fila</span></button>
            <button className="size-preview full" onClick={() => add(true)}><strong>{picked.title}</strong><span className="muted small-text">Ancho · toda la fila</span></button>
          </div>
          <button className="text" onClick={() => setPicked(null)}>Elegir otro</button>
        </div>
      ) : choices.length === 0 ? (
        <p className="muted">Ya tienes todos en Hoy.</p>
      ) : (
        <div className="stack tight">
          {choices.map((c) => (
            <button key={c.key} className="option" onClick={() => setPicked(c)}>
              <span className="grow"><strong>{c.title}</strong><br /><span className="muted small-text">{c.description}</span></span>
            </button>
          ))}
        </div>
      )}
    </dialog>
  )
}

/** Los widgets de Hoy, debajo de la sesión. Con `editing` (la dirección /hoy/editar) son los de «Editar Hoy». */
export function TodayWidgets({ core, act, screen, editing }: { core: WebApp; act: Act; screen: TodayScreen; editing: boolean }) {
  const widgets: WidgetView[] = JSON.parse(core.todayWidgetsJson())
  const [adding, setAdding] = useState(false)
  const [said, setSaid] = useState("")
  const [held, setHeld] = useState<string | null>(null)  // el cogido con el teclado
  const [order, setOrder] = useState<string[] | null>(null)  // el orden mientras se arrastra, hasta soltar
  const [dragKey, setDragKey] = useState<string | null>(null)
  const refoco = useRef<Foco | null>(null)
  const was = useRef(editing)
  const box = useRef<HTMLDivElement>(null)
  const dragging = useRef<{ key: string; grab: number; y: number; from: number } | null>(null)
  useEffect(() => {
    if (was.current !== editing) setSaid(editing ? core.editTodayOpened : core.editTodayClosed)
    was.current = editing
    if (!editing) setHeld(null)
  }, [editing, core])
  useLayoutEffect(() => {  // tras cada pintado: el foco vuelve al botón que se usó y el arrastrado sigue bajo el puntero
    const f = refoco.current
    refoco.current = null
    if (f) {
      const el = (b: string) => document.querySelector<HTMLButtonElement>(`[data-edit="${f.key}:${b}"]`)
      const target = el(f.boton); (target && !target.disabled ? target : el(OTRO[f.boton]))?.focus({ preventScroll: true })
    }
    follow()
  })
  const card = (key: string) => box.current?.querySelector<HTMLElement>(`[data-key="${key}"]`) ?? null
  const follow = () => {
    const d = dragging.current, el = d && card(d.key)
    if (!d || !el) return
    el.style.transform = ""
    el.style.transform = `translateY(${d.y - d.grab - el.getBoundingClientRect().top}px)`
  }
  const keys = widgets.map((w) => w.key)
  const shown = order ? order.map((k) => widgets.find((w) => w.key === k)!).filter(Boolean) : widgets
  const stop = () => { dragging.current = null; setOrder(null); setDragKey(null); box.current?.querySelectorAll<HTMLElement>("[data-key]").forEach((e) => { e.style.transform = "" }) }
  const drag = {
    key: dragKey,
    start: (e: React.PointerEvent, key: string) => {
      if (e.button !== 0 || held) return
      const top = card(key)!.getBoundingClientRect().top
      ;(e.currentTarget as HTMLElement).setPointerCapture(e.pointerId)
      dragging.current = { key, grab: e.clientY - top, y: e.clientY, from: keys.indexOf(key) }
      setOrder(keys); setDragKey(key)
      setSaid(core.widgetPickedAnnouncement(key))
    },
    move: (e: React.PointerEvent) => {
      const d = dragging.current
      if (!d) return
      d.y = e.clientY
      // Dónde cae: tantos sitios como widgets quedan por encima de su centro
      const target = keys.filter((k) => k !== d.key).filter((k) => { const r = card(k)!.getBoundingClientRect(); return e.clientY > r.top + r.height / 2 }).length
      const next = keys.filter((k) => k !== d.key); next.splice(target, 0, d.key)
      if (next.join() !== (order ?? keys).join()) { setOrder(next); setSaid(core.widgetPositionAnnouncement(d.key, target)) }
      else follow()
      if (e.clientY < 70) scrollBy(0, -12); else if (e.clientY > innerHeight - 70) scrollBy(0, 12)  // shortcut: solo al mover el puntero; Subir y Bajar cubren el resto
    },
    end: (_e: React.PointerEvent, ok: boolean) => {
      const d = dragging.current
      if (!d) return
      const to = (order ?? keys).indexOf(d.key)
      refoco.current = { key: d.key, boton: "grip" }
      stop()
      if (ok && to !== d.from) { act(() => core.moveWidget(d.key, to)); setSaid(core.widgetPositionAnnouncement(d.key, to)) }
    },
  }
  return (
    <>
      <div className="row">
        <span className="grow" />
        <button className="text" onClick={() => setAdding(true)}>Añadir a Hoy</button>
      </div>
      <p className="sr-only" aria-live="polite">{said}</p>
      {editing && <p className="sr-only" id="editar-ayuda">Espacio o intro coge el widget, las flechas lo mueven, espacio lo suelta y escape cancela. También puedes arrastrarlo o usar Subir y Bajar.</p>}
      <div className={`widgets${editing ? " editing" : ""}`} ref={box}>
        {editing
          ? shown.map((w, i) => <EditWidget key={w.key} w={w} index={i} count={shown.length} core={core} act={act} say={setSaid}
              refoco={refoco} held={held} setHeld={setHeld} drag={drag} />)
          : widgets.map((w) => <Widget key={w.key} w={w} core={core} act={act} screen={screen} />)}
      </div>
      {widgets.length === 0 && <p className="muted small-text">Sin widgets. Con «Añadir a Hoy» pones los que quieras.</p>}
      {adding && <AddWidget core={core} act={act} close={() => setAdding(false)} />}
    </>
  )
}
