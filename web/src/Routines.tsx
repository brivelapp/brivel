// Rutinas propias (Routines.kt): ejercicios con sus series y repeticiones y los días en que se hacen. Esos días
// sustituyen a la fuerza del plan; el resto del plan sigue igual.
import { useEffect, useRef, useState } from "react"
import type { WebApp } from "brivel-shared"
import type { Act } from "./Today"
import type { CustomExercise, ExerciseCard, Routine, RoutineExercise } from "./types"
import { Choice } from "./ProfileParts"
import { ExercisePicker } from "./Library"
import { ir, volver } from "./ruta"
import { preguntar } from "./preguntar"

export const DAYS: [string, string][] = [["MON", "L"], ["TUE", "M"], ["WED", "X"], ["THU", "J"], ["FRI", "V"], ["SAT", "S"], ["SUN", "D"]]
export const DAY_NAME: Record<string, string> = { MON: "lunes", TUE: "martes", WED: "miércoles", THU: "jueves", FRI: "viernes", SAT: "sábado", SUN: "domingo" }
export const daysText = (days: string[]) =>
  days.length ? DAYS.filter(([k]) => days.includes(k)).map(([k]) => DAY_NAME[k]).join(", ") : "sin días: no entra en el plan"

/** El aviso general queda detrás del diálogo: los errores al guardar se enseñan dentro de él. */
export function attempt(save: () => unknown, fail: (m: string) => void, done: () => void) {
  try { save() } catch (x) { return fail(x instanceof Error ? x.message : String(x)) }
  done()
}

export function Num({ label, value, onChange }: { label: string; value: number; onChange: (n: number) => void }) {
  return (
    <label className="field small-field">{label}
      <input inputMode="numeric" value={value || ""} onChange={(e) => onChange(parseInt(e.target.value.replace(/\D/g, "").slice(0, 3)) || 0)} />
    </label>
  )
}

/**
 * El editor de rutina a pantalla completa, con su dirección (decisión 6 del director; R3b C3 B con lo que pidieron las
 * críticas): «Cancelar» y «Guardar» arriba y siempre a la vista; lo escrito se guarda en el núcleo a cada cambio, así que
 * el atrás, cerrar la pestaña o recargar no lo pierden (Rutinas enseña el borrador); «Cancelar» con cambios pregunta antes
 * de descartarlos; «Añadir ejercicios» elige varios a la vez; y los días avisan antes de quitárselos a otra rutina.
 */
export function RoutineEditor({ core, act, id }: { core: WebApp; act: Act; id: string }) {
  const [r, setR] = useState<Routine | null>(() => { try { return JSON.parse(core.routineToEditJson(id)) } catch { return null } })
  const [picking, setPicking] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // Una rutina que ya no existe (borrada aquí o en otro dispositivo): a Rutinas, y el aviso dice por qué
  useEffect(() => { if (!r) { act(() => { core.routineToEditJson(id) }); ir("/entrenar/rutinas", true) } }, [])  // al abrir
  if (!r) return null
  const change = (next: Routine) => { setR(next); core.saveRoutineDraftJson(JSON.stringify(next)) }
  const timed = (name: string) => (JSON.parse(core.exerciseCardJson(name) ?? "null") as ExerciseCard | null)?.timed ?? false
  const setEx = (i: number, e: RoutineExercise) => change({ ...r, exercises: r.exercises.map((x, j) => (j === i ? e : x)) })
  const add = (names: string[]) => change({ ...r, exercises: [...r.exercises, ...names.filter((n) => !r.exercises.some((e) => e.name === n))
    .map((name) => timed(name) ? { name, sets: 3, low: 20, high: 40, linked: false } : { name, sets: 3, low: 8, high: 12, linked: false })] })
  const notes: string[] = JSON.parse(core.routineDayNotesJson(JSON.stringify(r)))
  const back = () => volver("/entrenar/rutinas")
  const cancel = async () => {
    const changed = (JSON.parse(core.routineDraftsJson()) as Routine[]).some((d) => d.id === r.id)
    if (changed && !await preguntar("¿Descartar los cambios?", "Descartar")) return
    core.discardRoutineDraft(r.id)
    back()
  }
  return (
    <main>
      <div className="row between editor-bar">
        <button className="secondary" onClick={cancel}>Cancelar</button>
        <button className="primary" onClick={() => attempt(() => core.saveRoutineJson(JSON.stringify(r)), (m) => { setError(m); scrollTo(0, 0) }, () => act(back, "Rutina guardada"))}>Guardar</button>
      </div>
      <h1>{id ? "Editar rutina" : "Nueva rutina"}</h1>
      {/* El error, arriba y a la vista: «Guardar» también está arriba */}
      {error && <p className="caution-text" role="alert">{error}</p>}
      <label className="field">Nombre
        <input className="text" value={r.name} onChange={(e) => change({ ...r, name: e.target.value })} placeholder="Torso, Pierna…" />
      </label>
      <h2 className="section-title" id="routine-days">Qué días la haces</h2>
      <div className="day-chips" role="group" aria-labelledby="routine-days">
        {DAYS.map(([k, l]) => {
          const on = r.days.includes(k)
          return <button key={k} className="chip" aria-pressed={on} aria-label={DAY_NAME[k]}
            onClick={() => change({ ...r, days: on ? r.days.filter((d) => d !== k) : [...r.days, k] })}>{l}</button>
        })}
      </div>
      {/* Antes de guardar, qué rutina pierde ese día (UX-R03b-006); se anuncia al elegirlo (R9) */}
      <div className="stack tight" aria-live="polite">
        {notes.map((n) => <p key={n} className="caution-text small-text">{n}</p>)}
        <p className="muted small">Esos días sustituye a la fuerza de tu plan. Un día solo puede tener una rutina.</p>
      </div>
      <h2 className="section-title">Ejercicios</h2>
      {r.exercises.length === 0 && <p className="muted small-text">Añade los ejercicios: puedes elegir varios a la vez.</p>}
      {r.exercises.map((e, i) => (
        <div key={e.name} className="module routine-exercise">
          <div className="row">
            <strong className="grow">{e.name}</strong>
            <button className="link" aria-label={`Quitar ${e.name}`}
              onClick={() => change({ ...r, exercises: r.exercises.filter((_, j) => j !== i) })}>Quitar</button>
          </div>
          <div className="row wrap">
            <Num label="Series" value={e.sets} onChange={(sets) => setEx(i, { ...e, sets })} />
            <Num label={timed(e.name) ? "Desde (s)" : "Desde (reps)"} value={e.low} onChange={(low) => setEx(i, { ...e, low })} />
            <Num label={timed(e.name) ? "Hasta (s)" : "Hasta (reps)"} value={e.high} onChange={(high) => setEx(i, { ...e, high })} />
          </div>
          {i > 0 && (
            <label className="check"><input type="checkbox" checked={e.linked} onChange={(v) => setEx(i, { ...e, linked: v.target.checked })} /> En superserie con el anterior</label>
          )}
        </div>
      ))}
      <button className="secondary hug" onClick={() => setPicking(true)}>Añadir ejercicios</button>
      {picking && <ExercisePicker core={core} close={() => setPicking(false)} many={(names) => { setPicking(false); add(names) }} />}
      <Choice label="Reserva al acabar cada serie" options={[0, 1, 2, 3, 4, 5].map((n): [number, string] => [n, n === 0 ? "Hasta no poder más" : `${n}`])}
        value={r.rir} onChange={(rir) => change({ ...r, rir })} />
      <p className="muted small">Brivel te propone el peso con lo que apuntes, sin subir nunca más de un 10 % de una vez.</p>
      {id && <button className="link" onClick={async () => await preguntar(`¿Borrar la rutina «${r.name}»?`, "Borrar")
        && act(() => { core.deleteRoutine(id); back() }, "Rutina borrada")}>Borrar rutina</button>}
    </main>
  )
}

/** Un ejercicio propio; desde la Biblioteca sin resultados, con lo buscado como nombre (R3b C6). */
export function NewExercise({ core, act, close, name = "" }: { core: WebApp; act: Act; close: () => void; name?: string }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => { dialog.current?.showModal() }, [])
  const patterns: [string, string][] = Object.entries(JSON.parse(core.patternLabelsJson()))
  const [e, setE] = useState<CustomExercise>({ name, pattern: patterns[0][0], timed: false })
  const [error, setError] = useState<string | null>(null)
  return (
    <dialog ref={dialog} className="sheet" onClose={close} aria-label="Nuevo ejercicio">
      <h2>Nuevo ejercicio</h2>
      <label className="field">Nombre
        <input className="text" value={e.name} onChange={(v) => setE({ ...e, name: v.target.value })} />
      </label>
      <label className="field">Tipo
        <select value={e.pattern} onChange={(v) => setE({ ...e, pattern: v.target.value })}>
          {patterns.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
      </label>
      <label className="row"><input type="checkbox" checked={e.timed} onChange={(v) => setE({ ...e, timed: v.target.checked })} /> Va por tiempo, no por repeticiones</label>
      {error && <p className="caution-text" role="alert">{error}</p>}
      <button className="primary" onClick={() => attempt(() => core.saveCustomExerciseJson(JSON.stringify(e)), setError, () => act(close, "Ejercicio guardado"))}>Guardar</button>
      <button className="secondary" onClick={close}>Cancelar</button>
    </dialog>
  )
}

/** En Entrenar: las rutinas propias, sus borradores y el botón para crear otra (el editor tiene su dirección). */
export function RoutinesCard({ core, act }: { core: WebApp; act: Act }) {
  const [adding, setAdding] = useState(false)
  const routines: Routine[] = JSON.parse(core.routinesJson())
  const drafts: Routine[] = JSON.parse(core.routineDraftsJson())
  const custom: CustomExercise[] = JSON.parse(core.customExercisesJson())
  const draftNew = drafts.find((d) => d.id === "")
  return (
    <section className="module">
      <button className="primary" onClick={() => ir("/entrenar/rutinas/nueva")}>Nueva rutina</button>
      {/* Lo escrito y sin guardar se ve y se retoma: el atrás no lo pierde (R2 sobre R3b C3) */}
      {draftNew && (
        <button className="row option" onClick={() => ir("/entrenar/rutinas/nueva")}>
          <span className="grow">{draftNew.name.trim() || "Rutina nueva"}<span className="muted small"> · Borrador sin guardar</span></span>
        </button>
      )}
      {routines.length === 0 && !draftNew && <p className="muted small-text">{core.emptyRoutines}</p>}
      {routines.map((r) => (
        <button key={r.id} className="row option" onClick={() => ir(`/entrenar/rutinas/${r.id}`)}>
          <span className="grow">{r.name}<span className="muted small"> · {r.exercises.length === 1 ? "1 ejercicio" : `${r.exercises.length} ejercicios`} · {daysText(r.days)}
            {drafts.some((d) => d.id === r.id) && " · cambios sin guardar"}</span></span>
        </button>
      ))}
      <h3>Ejercicios propios</h3>
      {custom.map((e) => (
        <div key={e.name} className="row">
          <span className="grow">{e.name}</span>
          <button className="link" aria-label={`Borrar ${e.name}`} onClick={async () => await preguntar(`¿Borrar el ejercicio «${e.name}»?`, "Borrar")
            && act(() => core.deleteCustomExercise(e.name), "Ejercicio borrado")}>Borrar</button>
        </div>
      ))}
      <button className="secondary" onClick={() => setAdding(true)}>Nuevo ejercicio</button>
      {custom.length === 0 && <p className="muted small-text">Si falta alguno en la biblioteca, créalo aquí.</p>}
      {adding && <NewExercise core={core} act={act} close={() => setAdding(false)} />}
    </section>
  )
}
