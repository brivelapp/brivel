// Piezas del perfil (lienzo de Pulso, opción B), las mismas que ProfileParts.kt y ProfileParts.swift de las apps
import { useSyncExternalStore, type ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import { Icon, SPORT_ICON, type Act } from "./Today"
import { check, chevronLeft, chevronRight, minus, plus } from "./icons"

/** Forma del JSON de UserProfile (shared/.../app/Data.kt). */
export interface Profile {
  birthYear: number | null
  level: string
  strength: string
  cardio: string[]
  days: Record<string, number>
  [key: string]: unknown  // el resto (cribado, renombrar actividades) se guarda tal cual
}

export const SPORT_NAME: Record<string, string> = { running: "Correr", cycling: "Bici", swimming_pool: "Nadar" }
const DAYS: [string, string, string][] = [["MON", "L", "Lunes"], ["TUE", "M", "Martes"], ["WED", "X", "Miércoles"],
  ["THU", "J", "Jueves"], ["FRI", "V", "Viernes"], ["SAT", "S", "Sábado"], ["SUN", "D", "Domingo"]]
export const STRENGTH_CHOICES: [string, string, string][] = [["gym", "Gimnasio", "Con máquinas, barras y mancuernas"],
  ["bodyweight", "En casa", "Con tu peso y poco material"], ["none", "Sin fuerza", "Solo resistencia"]]
export const LEVEL_CHOICES: [string, string, string][] = [["beginner", "Empiezo", "Hace meses que no entreno"],
  ["intermediate", "A veces", "Una o dos veces por semana"], ["advanced", "A menudo", "Tres o más veces por semana"]]

/** Correr, bici y nadar como pastillas con icono. Caminar no aparece: siempre cuenta. */
export function SportPicker({ core, cardio, onChange }: { core: WebApp; cardio: string[]; onChange: (c: string[]) => void }) {
  return (
    <div className="stack">
      <div className="pills">
        {core.pickableCardio.map((s) => {
          const on = cardio.includes(s)
          return (
            <button key={s} className={`pill${on ? " on" : ""}`} aria-pressed={on} onClick={() => onChange([...core.toggleCardio(cardio, s)])}>
              <Icon src={SPORT_ICON[s]} size={20} />{SPORT_NAME[s]}
            </button>
          )
        })}
      </div>
    </div>
  )
}

/**
 * La semana, un día por fila: deslizar de 15 en 15 o escribir los minutos (de 0 a 5 h; 0 o vacío, ese día queda libre).
 * En filas y en horizontal, desplazar la página no mueve nada, y escribir la cifra evita afinar con el dedo.
 */
/** La semana con − y + de 15 en 15 minutos (decidido el 2026-11-23: solo botones, sin deslizador); el número se puede escribir. */
export function WeekBars({ core, days, onCommit }:
  { core: WebApp; days: Record<string, number>; onCommit: (d: Record<string, number>) => void }) {
  const top = core.maxDayMinutes
  const count = Object.values(days).filter((m) => m > 0).length
  const put = (d: string, m: number) => onCommit({ ...days, [d]: Math.min(top, Math.max(0, Math.round(m) || 0)) })
  return (
    <div className="stack">
      <div className="row between">
        <span className="muted">{count === 1 ? "1 día" : `${count} días`}</span>
        <span className="mono week-total">{core.weekTime(JSON.stringify(days))}</span>
      </div>
      <div className="settings-list">
        {DAYS.map(([d, , name]) => {
          const m = days[d] ?? 0
          return (
            <div key={d} className={`week-row${m === 0 ? " free" : ""}`}>
              <span className="week-day">{name}</span>
              <button className="icon-button" aria-label={`Menos minutos el ${name.toLowerCase()}`} disabled={m === 0} onClick={() => put(d, m - 15)}><Icon src={minus} size={20} /></button>
              <input className="week-number" type="number" inputMode="numeric" min={0} max={top} value={m === 0 ? "" : m} placeholder="—"
                aria-label={`Minutos el ${name.toLowerCase()}`} onChange={(e) => put(d, Number(e.target.value))} />
              <button className="icon-button" aria-label={`Más minutos el ${name.toLowerCase()}`} disabled={m >= top} onClick={() => put(d, m + 15)}><Icon src={plus} size={20} /></button>
            </div>
          )
        })}
      </div>
    </div>
  )
}

/** Lista de opciones con ✓ (una o varias): lo elegido se ve sin depender del color. */
export function CheckList({ options, selected, onToggle, label }:
  { options: [string, string, string?][]; selected: string[]; onToggle: (key: string) => void; label: string }) {
  return (
    <div className="settings-list" role="group" aria-label={label}>
      {options.map(([k, l, hint]) => {
        const on = selected.includes(k)
        return (
          <button key={k} className="settings-row" aria-pressed={on} onClick={() => onToggle(k)}>
            <span className="settings-name grow">{l}{hint && <><br /><span className="muted small-text">{hint}</span></>}</span>
            {on && <span className="check-mark" aria-hidden="true"><Icon src={check} size={22} /></span>}
          </button>
        )
      })}
    </div>
  )
}

/** Una pantalla propia dentro de una pestaña: título una vez, arriba, con un chevron para volver. */
// Corte único del ordenador y la tableta (T8.2): el mismo 900 que en styles.css
const ANCHO = typeof matchMedia === "function" ? matchMedia("(min-width: 900px)") : null
/** Lista y detalle a la vez: ≥ 900 px de ancho. */
export const useAncho = () => useSyncExternalStore(
  (f) => { ANCHO?.addEventListener("change", f); return () => ANCHO?.removeEventListener("change", f) }, () => !!ANCHO?.matches)

/**
 * Lista a la izquierda y la subpantalla (una ruta, no un estado aparte) a la derecha, en un `aside` (T8.2, R5 §P2 B).
 * Sin subpantalla, el `aside` invita a elegir una fila.
 */
export function Split({ top, list, title, children, className = "" }: { className?: string; top?: ReactNode; list: ReactNode; title?: string; children?: ReactNode }) {
  return (
    <main className={`wide ${className}`.trim()}>
      {top}
      <div className="layout split">
        <div className="col">{list}</div>
        <aside aria-label={title ?? "Detalle"} data-detalle={title ? "" : undefined}>
          {title ? <><h2 tabIndex={-1}>{title}</h2><div className="stack">{children}</div></> : <p className="muted">Elige una fila para verla aquí.</p>}
        </aside>
      </div>
    </main>
  )
}

export function SubScreen({ title, back, backLabel, children }: { title: string; back: () => void; backLabel: string; children: ReactNode }) {
  return (
    <main className="wide">
      <div className="row">
        <button className="back" aria-label={backLabel} onClick={back}><Icon src={chevronLeft} size={24} /></button>
        <h1 className="grow">{title}</h1>
      </div>
      <div className="stack">{children}</div>
    </main>
  )
}

/** Opciones cortas en una sola fila (fuerza, nivel y «¿Cómo estás hoy?»). */
export function Segmented({ options, selected, onSelect, label }:
  { options: [string, string][]; selected: string; onSelect: (k: string) => void; label: string }) {
  return (
    <div className="segmented" role="radiogroup" aria-label={label}>
      {options.map(([k, l]) => (
        <button key={k} type="button" role="radio" aria-checked={k === selected} className={k === selected ? "on" : ""} onClick={() => onSelect(k)}>{l}</button>
      ))}
    </div>
  )
}

/** Opciones con explicación, una por tarjeta (bienvenida). */
export function ChoiceCards({ options, selected, onSelect, label, inside }:
  { options: [string, string, string][]; selected: string | null; onSelect: (k: string) => void; label: string; inside?: Record<string, ReactNode> }) {
  return (
    <div className="stack" role="radiogroup" aria-label={label}>
      {options.map(([k, title, detail]) => {
        const card = (
          <button key={k} type="button" role="radio" aria-checked={k === selected} className={`choice${k === selected ? " on" : ""}`} onClick={() => onSelect(k)}>
            <span className="choice-title">{title}</span>
            <span className="muted">{detail}</span>
          </button>
        )
        // Elegida, lo que pregunta va dentro de su tarjeta (Gabriel, 2026-12-31)
        return k === selected && inside?.[k] ? <div key={k} className="choice-open">{card}{inside[k]}</div> : card
      })}
    </div>
  )
}

/** Opciones cortas (de 2 a 8) en cápsulas, como ChipChoice de iOS y los Chip de Android; las listas largas siguen en <select>. */
export function Choice<T extends string | number>({ label, options, value, onChange }:
  { label: string; options: [T, string][]; value: T; onChange: (v: T) => void }) {
  return (
    <fieldset className="field">
      <legend>{label}</legend>
      <div className="chips" role="group" aria-label={label}>
        {options.map(([k, l]) => (
          <button key={String(k)} type="button" className="chip" aria-pressed={value === k} onClick={() => onChange(k)}>{l}</button>
        ))}
      </div>
    </fieldset>
  )
}

/** Una parte plegada en una línea, como «La más cerca» de Progreso: se abre al tocarla (Progreso y Entrenar). */
export function Fold({ title, line, children, open, id }: { title: string; line: string | null; children: ReactNode; open?: boolean; id?: string }) {
  return (
    <details className="module fold" open={open} data-fold={id}>
      <summary><span className="grow"><strong>{title}</strong>{line && <><br /><span className="muted small-text">{line}</span></>}</span><span className="chev" aria-hidden><Icon src={chevronRight} size={22} /></span></summary>
      <div className="fold-body">{children}</div>
    </details>
  )
}

/**
 * Una tarjeta que invita a algo, con su acción y, si se puede, «Cerrar» (Callout de R6; decisión 7 del director: una sola
 * invitación a conectar por pantalla, que se puede cerrar). La misma pieza servirá para los vacíos de Progreso (R3c P4).
 */
/** Baja un archivo de texto. */
export function descargar(texto: string, nombre: string) {
  const a = document.createElement("a")
  a.href = URL.createObjectURL(new Blob([texto], { type: "application/json" }))
  a.download = nombre
  a.click()
  URL.revokeObjectURL(a.href)
}

/** Lo guardado que no se pudo leer (núcleo: Rescue.kt): en Hoy y, si no se salvó ni el perfil, en la portada. */
export function Rescate({ core, act }: { core: WebApp; act: Act }) {
  const text = core.rescueText
  return text ? <Callout title={core.rescueTitle} text={text} action={core.rescueSave} onAction={() => descargar(core.rescueJson() ?? "", core.rescueFileName())}
    closeText={core.rescueDiscard} onClose={() => act(() => core.forgetRescue())} /> : null
}

export function Callout({ title, text, action, onAction, onClose, closeText = "Cerrar" }:
  { title: string; text: string; action: string; onAction: () => void; onClose?: () => void; closeText?: string }) {
  return (
    <section className="module callout" aria-label={title}>
      <h3>{title}</h3>
      <p className="muted small-text">{text}</p>
      <div className="row wrap">
        <button className="secondary" onClick={onAction}>{action}</button>
        {onClose && <button className="secondary" onClick={onClose}>{closeText}</button>}
      </div>
    </section>
  )
}

/** Una fila que abre su propia pantalla: título, valor y ›. */
export function RowButton({ title, value, onClick, current }: { title: string; value: string; onClick: () => void; current?: boolean }) {
  return (
    <button className="module row-button" aria-current={current ? "page" : undefined} onClick={onClick}>
      <span className="grow"><strong>{title}</strong><br /><span className="muted small-text">{value}</span></span>
      <span className="chev" aria-hidden><Icon src={chevronRight} size={22} /></span>
    </button>
  )
}
