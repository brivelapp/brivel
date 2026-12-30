// Entrenar ahora o apuntarla después (núcleo: StrengthFlow.kt; aprobado por Gabriel el 2026-12-30), como StrengthFlow.kt
// de Android y StrengthFlow.swift de iOS.
import { useEffect, useRef, useState } from "react"
import type { WebApp } from "brivel-shared"
import { Icon, type Act } from "./Today"
import { chevronRight } from "./icons"
import type { DoneRow, StrengthButtons } from "./types"

export const strengthButtons = (core: WebApp, date: string): StrengthButtons => JSON.parse(core.strengthButtonsJson(date))

/** Los botones de la fuerza de un día. `half`: en Hoy, la tarjeta dice lo que falta y este da solo las dos salidas. */
export function StrengthActions({ core, act, date, openStrength, half }:
  { core: WebApp; act: Act; date: string; openStrength: (date: string) => void; half?: boolean }) {
  const [after, setAfter] = useState(false)
  const b = strengthButtons(core, date)
  return (
    <>
      {half && b.half && <>
        <div className="row"><strong className="grow">{core.strengthHalfTitle}</strong><span className="mono muted small">{core.strengthCount(date)}</span></div>
        <span className="progress" aria-hidden="true"><span style={{ width: `${(b.half.done / Math.max(b.half.sets, 1)) * 100}%` }} /></span>
      </>}
      {b.open && <button className="primary" data-strength={date} onClick={() => openStrength(date)}>{half && b.half ? "Seguir" : b.open}</button>}
      {b.half && <button className="secondary" onClick={() => act(() => core.finishTraining(date))}>{core.strengthFinish}</button>}
      {b.after && <button className={b.open ? "secondary" : "primary"} aria-haspopup="dialog" onClick={() => setAfter(true)}>{b.after}</button>}
      {half && b.half && <p className="muted small-text">{core.strengthHalfNote}</p>}
      {after && <DoneDialog core={core} act={act} date={date} close={() => setAfter(false)} />}
    </>
  )
}

/** «¿Terminas aquí?»: con series por hacer, «Terminar» pregunta qué hacer con lo apuntado. */
export function EndDialog({ core, date, finish, later, back }:
  { core: WebApp; date: string; finish: () => void; later: () => void; back: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => { ref.current?.showModal(); ref.current?.querySelector<HTMLElement>("h2")?.focus() }, [])
  return (
    <dialog className="sheet" ref={ref} onClose={back} aria-labelledby="terminar-titulo">
      <h2 id="terminar-titulo" tabIndex={-1}>{core.strengthEndTitle}</h2>
      <p className="muted">{core.strengthHalfText(date)}</p>
      <button className="primary" onClick={finish}>{core.strengthEndSave}</button>
      <button className="secondary" onClick={later}>{core.strengthEndLater}</button>
      <button className="secondary" onClick={() => ref.current?.close()}>{core.strengthEndBack}</button>
    </dialog>
  )
}

const number = (text: string) => parseInt(text.replace(/\D/g, "").slice(0, 3)) || 0

/** «Ya la he hecho»: los ejercicios con lo que tocaba, para guardar tal cual o corregir. Sin cronómetro ni descansos. */
function DoneDialog({ core, act, date, close }: { core: WebApp; act: Act; date: string; close: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const [plan] = useState<DoneRow[]>(() => JSON.parse(core.strengthDoneRowsJson(date)))
  const [rows, setRows] = useState(plan)
  // El peso, como texto: «42,» a medio escribir no es un número
  const [weights, setWeights] = useState(() => plan.map((r) => r.weightKg == null ? "" : String(r.weightKg).replace(".", ",")))
  const [open, setOpen] = useState(-1)
  useEffect(() => { ref.current?.showModal(); ref.current?.querySelector<HTMLElement>("h2")?.focus() }, [])
  const change = (i: number, c: Partial<DoneRow>) => setRows(rows.map((r, n) => n === i ? { ...r, ...c } : r))
  const edited = JSON.stringify(rows) !== JSON.stringify(plan)
  const save = () => { ref.current?.close(); act(() => core.saveStrengthDone(date, JSON.stringify(rows))) }
  return (
    <dialog className="sheet" ref={ref} onClose={close} aria-labelledby="hecha-titulo">
      <div className="row"><h2 className="grow" id="hecha-titulo" tabIndex={-1}>{core.strengthAfterTitle}</h2>
        <button className="secondary" onClick={() => ref.current?.close()}>Cancelar</button></div>
      <p className="muted small-text">{core.strengthAfterNote}</p>
      <ul className="move-days">
        {rows.map((r, i) => (
          <li key={r.exercise} className="done-row">
            <button className="done-open" aria-expanded={open === i} onClick={() => setOpen(open === i ? -1 : i)}>
              <strong className="grow">{r.exercise}</strong><span className="mono muted small-text">{core.doneRowText(JSON.stringify(r))}</span><Icon src={chevronRight} size={18} />
            </button>
            {open === i && <div className="row wrap">
              <label className="field done-field">Series<input inputMode="numeric" value={r.sets} onChange={(e) => change(i, { sets: Math.min(20, number(e.target.value)) })} /></label>
              <label className="field done-field">{r.timed ? "Segundos" : "Repeticiones"}<input inputMode="numeric" value={r.reps || ""} onChange={(e) => change(i, { reps: number(e.target.value) })} /></label>
              <label className="field done-field">Peso (kg)<input inputMode="decimal" placeholder="—" value={weights[i]} onChange={(e) => {
                const text = e.target.value.replace(/[^\d.,]/g, "")
                setWeights(weights.map((w, n) => n === i ? text : w))
                change(i, { weightKg: parseFloat(text.replace(",", ".")) || null })
              }} /></label>
            </div>}
          </li>
        ))}
      </ul>
      <button className="primary" onClick={save}>{edited ? core.strengthAfterSaveEdited : core.strengthAfterSave}</button>
    </dialog>
  )
}
