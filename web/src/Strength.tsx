// Sesión de fuerza a pantalla completa, como StrengthSession.kt: Serie (una cada vez) y Sesión (toda la sesión en tabla)
import { useEffect, useRef, useState, type ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import type { FigureLines, LoggedSet, NextSet, RestState, StrengthExercise, StrengthScreen } from "./types"
import { Icon, localToday, type Act } from "./Today"
import { Choice, Segmented } from "./ProfileParts"
import { ExercisePicker, ExerciseSheet } from "./Library"
import check from "../../iosApp/iosApp/Assets.xcassets/check.imageset/check.svg"
import back from "../../iosApp/iosApp/Assets.xcassets/chevron_left.imageset/chevron_left.svg"

const kgText = (w: number | null) => (w == null ? "Sin peso" : String(w).replace(".", ","))
const amount = (reps: number, timed: boolean) => (timed ? `${reps}″` : String(reps))
const setText = (s: LoggedSet, timed: boolean) => (s.weightKg != null ? `${kgText(s.weightKg)} × ` : "") + amount(s.reps, timed)
const effort = (rir: number) => (rir === 0 ? "Hasta no poder más" : `Termina con ${rir} en reserva`)
const clock = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`
const pendingIndex = (list: StrengthExercise[]) => list.findIndex((e) => e.done.length < e.sets)
// Marca del tipo de serie en la tabla (SET_KINDS del núcleo), con su nombre para quien no vea la letra
const KIND_SHORT: Record<string, string> = { warmup: "C", drop: "D", failure: "F" }
const KIND_LABEL: Record<string, string> = { warmup: "Calentamiento", drop: "Descendente", failure: "Al fallo" }

/** Figura del patrón de movimiento: cuerpo en el color del texto y, en verde, lo que trabaja. */
export function Figure({ core, pattern, size = 52 }: { core: WebApp; pattern: string; size?: number }) {
  const json = core.figureJson(pattern)
  if (!json) return null
  const f: FigureLines = JSON.parse(json)
  const points = (l: number[]) => l.map((v, i) => (i % 2 ? `${v} ` : `${v},`)).join("")
  return (
    <svg className="figure" width={size} height={size} viewBox="0 0 48 48" aria-hidden="true">
      {f.body.map((l, i) => <polyline key={`b${i}`} points={points(l)} className="fig-body" />)}
      {f.work.map((l, i) => <polyline key={`w${i}`} points={points(l)} className="fig-work" />)}
      <circle cx={f.head[0]} cy={f.head[1]} r="3" className="fig-body" />
    </svg>
  )
}

export function Strength({ core, date, act, close }: { core: WebApp; date: string; act: Act; close: () => void }) {
  const json = core.strengthJson(date)
  const screen: StrengthScreen | null = json ? JSON.parse(json) : null
  const exercises = screen?.exercises ?? []
  // El descanso lo guarda el núcleo (Rest.kt, UX T4): sobrevive a recargar y «Deshacer» lo devuelve con la serie
  const restJson = core.restJson(date)
  const rest: RestState | null = restJson ? JSON.parse(restJson) : null
  const restEnd = rest && rest.endsAt > Date.now() ? rest.endsAt : null
  const [mode, setMode] = useState("set")
  // Al abrir o recargar, donde se dejó: la serie que toca tras la última apuntada (R4 P-05, UX-R10W-009)
  const [resume] = useState(() => { const r = core.resumeSetJson(date); return r ? JSON.parse(r) as NextSet : null })
  const [current, setCurrent] = useState(() => resume?.exercise ?? Math.max(0, pendingIndex(exercises)))
  const [setNo, setSetNo] = useState(() => resume?.set ?? (exercises[Math.max(0, pendingIndex(exercises))]?.done.length ?? 0) + 1)
  const [logged, setLogged] = useState<[StrengthExercise, LoggedSet] | null>(() => {  // la última serie apuntada
    const ex = rest && exercises.find((x) => x.name === rest.exercise)
    const set = ex && ex.done.find((d) => d.set === rest!.set)
    return ex && set ? [ex, set] : null
  })
  const [restView, setRestView] = useState(restEnd != null)  // tras "Serie hecha"; al abrir una serie de la tabla, la serie y el descanso abajo
  const [picking, setPicking] = useState(false)  // entreno libre: eligiendo un ejercicio que añadir
  const [adding, setAdding] = useState(false)  // «Otra serie»: una de más en un ejercicio ya acabado

  useEffect(() => { if (!screen) close() }, [screen, close])
  const title = useRef<HTMLHeadingElement>(null)
  useEffect(() => { title.current?.focus() }, [])  // al abrir, el foco en la sesión y no en la página de detrás
  // La pantalla no se apaga entre series, donde el navegador lo permite
  useEffect(() => {
    let lock: { release: () => Promise<void> } | null = null
    const nav = navigator as Navigator & { wakeLock?: { request: (t: "screen") => Promise<{ release: () => Promise<void> }> } }
    nav.wakeLock?.request("screen").then((l) => { lock = l }, () => {})
    return () => { lock?.release().catch(() => {}) }
  }, [])
  // Solo el final del descanso: la cuenta atrás la pinta su propio componente (useLeft), sin repintar la sesión (UX-R10W-002).
  // Al acabar con la sesión abierta, vibra y lo dice el aviso, también al lector de pantalla (R4 P-04 B, R9)
  useEffect(() => {
    if (restEnd == null) return
    const t = window.setTimeout(() => { navigator.vibrate?.([300, 150, 300]); act(() => core.restDone) }, Math.max(0, restEnd - Date.now()))
    return () => clearTimeout(t)
  }, [restEnd])  // solo cuando cambia el final: act es otra función en cada pintado de App, pero hace lo mismo
  // «Deshacer» de «Serie hecha» (o borrarla) quitó la serie apuntada: se vuelve a ella, sin descanso (R4 P-02)
  const loggedIndex = logged ? exercises.findIndex((x) => x.name === logged[0].name) : -1
  if (logged && !exercises[loggedIndex]?.done.some((d) => d.set === logged[1].set)) {
    setLogged(null)
    setRestView(false)
    if (loggedIndex >= 0) { setCurrent(loggedIndex); setSetNo(logged[1].set) }
  }
  if (!screen) return null
  const e = exercises[current]
  const pending = pendingIndex(exercises)

  /** La serie que toca según el núcleo (alterna las superseries); sin ninguna, la sesión completa. */
  const goNext = (from: number) => {
    const json = core.nextSetJson(date, from)
    const next: NextSet | null = json ? JSON.parse(json) : null
    if (next) { setCurrent(next.exercise); setSetNo(next.set) }
    else {
      const fresh: StrengthExercise[] = JSON.parse(core.strengthJson(date) ?? "null")?.exercises ?? []
      setCurrent(Math.max(0, Math.min(from, fresh.length - 1)))
      setSetNo((fresh[from]?.sets ?? 0) + 1)
    }
    return next
  }
  const save = (ex: StrengthExercise, weight: string, reps: number, kind: string | null) => {
    const editing = ex.done.find((d) => d.set === setNo)
    // Una serie nueva la apunta setDone, que empieza el descanso si toca (en una superserie, al acabar la ronda) y se deshace
    act(() => editing ? core.logSet(date, ex.name, setNo, weight, reps, editing.rir ?? null, kind) : core.setDone(date, ex.name, setNo, weight, reps, kind))
    const w = weight.trim() === "" ? null : parseFloat(weight.replace(",", "."))
    setLogged([ex, { set: setNo, weightKg: w, reps, rir: editing?.rir ?? null, kind }])
    setAdding(false)
    goNext(current)
    if (!editing && core.restJson(date)) setRestView(true)
  }
  /** «Borrar la serie»: el camino fijo, sin límite de tiempo, de «Deshacer» (decisión 1 del director); sigue por la que toca. */
  const remove = (ex: StrengthExercise, set: number) => {
    act(() => core.deleteSet(date, ex.name, set))
    setLogged(null)
    setRestView(false)
    goNext(exercises.findIndex((x) => x.name === ex.name))
  }
  const rate = (rir: number) => {
    if (!logged) return
    const [ex, s] = logged
    act(() => core.logSet(date, ex.name, s.set, s.weightKg == null ? "" : String(s.weightKg), s.reps, rir, s.kind))
    setLogged([ex, { ...s, rir }])
  }
  // Entreno libre: cada cambio vuelve a buscar la serie que toca (puede haber una nueva, o haberse ido la actual)
  const edit = (f: () => void, success?: string) => { act(f, success); goNext(current) }
  /** Una serie de más en el ejercicio `i` (en el libre, también en su lista de series); se apunta en la vista Serie. */
  const more = (i: number) => {
    const ex = exercises[i]
    if (screen.free) act(() => core.changeWorkoutSets(ex.name, 1))
    setCurrent(i); setSetNo(ex.done.length + 1); setAdding(true); setMode("set"); setRestView(false)
  }
  // Tras acabar un ejercicio, la serie de más: ya ha pasado al siguiente o a «Sesión completa»
  const againIndex = logged ? exercises.findIndex((x) => x.name === logged[0].name) : -1
  const again = againIndex >= 0 && mode === "set" && !adding && exercises[againIndex].done.length >= exercises[againIndex].sets ? againIndex : -1

  return (
    <main className="strength">
      <div className="row">
        <button className="back" aria-label="Cerrar la sesión" onClick={close}><Icon src={back} size={22} /></button>
        <h1 className="grow strength-title" tabIndex={-1} ref={title}>{screen.title}</h1>
        <span className="mono muted small">
          {exercises.reduce((a, x) => a + x.done.length, 0)}/{exercises.reduce((a, x) => a + x.sets, 0)} series
        </span>
      </div>
      <Segmented options={[["set", "Serie"], ["session", "Sesión"]]} selected={mode} onSelect={setMode} label="Vista" />
      {mode === "session" && screen?.notes && <p className="muted small-text">{screen.notes}</p>}
      {screen.free && exercises.length === 0
        ? <section className="module"><p className="muted">Tu entreno está vacío. Añade el primer ejercicio y apunta cada serie.</p></section>
        : mode === "session"
        ? exercises.map((ex, i) => (
          <SessionRows key={ex.name} e={ex} isCurrent={i === current} currentSet={setNo}
            open={(n) => { setCurrent(i); setSetNo(n); setMode("set"); setRestView(false) }}>
            {!screen.free && <button className="text" onClick={() => more(i)}>Otra serie</button>}
            {screen.free && (
              <>
                <div className="row wrap">
                  <button className="text" onClick={() => more(i)}>Otra serie</button>
                  {ex.sets > Math.max(1, ex.done.length) && <button className="text" onClick={() => edit(() => core.changeWorkoutSets(ex.name, -1))}>Una serie menos</button>}
                  <button className="text" aria-label={`Quitar ${ex.name}`} onClick={() => (ex.done.length === 0 || confirm(`¿Quitar ${ex.name} y sus series de hoy?`))
                    && edit(() => core.removeWorkoutExercise(ex.name), "Ejercicio quitado")}>Quitar</button>
                </div>
                {i > 0 && (
                  <label className="check"><input type="checkbox" checked={ex.superset != null && exercises[i - 1].superset === ex.superset}
                    onChange={(v) => edit(() => core.linkWorkoutExercise(ex.name, v.target.checked))} /> En superserie con el anterior</label>
                )}
              </>
            )}
          </SessionRows>
        ))
        : restEnd != null && rest && restView
          ? <Rest end={restEnd} total={rest.seconds} e={e} setNo={setNo} logged={logged} rate={rate} remove={remove}
              adjust={(s) => act(() => core.adjustRest(s))} skip={() => act(() => core.skipRest())} />
          : e && (adding || !(setNo > e.sets && pending < 0))
            ? <SetView key={`${e.name}-${setNo}-${e.done.length}`} core={core} e={e} setNo={setNo} next={exercises[current + 1]} done={(w, r, k) => save(e, w, r, k)}
                remove={() => remove(e, setNo)} restOver={rest && restEnd == null ? rest.endsAt : null}
                swap={!screen.free && date >= localToday() && e.done.length === 0 ? (r) => act(() => core.swapExercise(date, e.name, r), "Ejercicio cambiado") : undefined} />
            : <Finished other={screen.other} close={close} />}
      {again >= 0 && <button className="text" onClick={() => more(again)}>Otra serie de {exercises[again].name}</button>}
      {screen.free && (
        <div className="row wrap">
          <button className="secondary" onClick={() => setPicking(true)}>Añadir ejercicio</button>
          {mode === "session" && <button className="link" onClick={() => confirm("¿Descartar el entreno de hoy y las series que has apuntado en él?")
            && act(() => { core.discardWorkout(); close() }, "Entreno descartado: hoy vuelve a tu plan")}>Descartar el entreno</button>}
        </div>
      )}
      {picking && <ExercisePicker core={core} close={() => setPicking(false)}
        choose={(name) => { setPicking(false); setRestView(false); edit(() => core.addWorkoutExercise(name)) }} />}
      {restEnd != null && rest && (mode === "session" || !restView) && <RestBar end={restEnd} total={rest.seconds} />}
    </main>
  )
}

function SetView({ core, e, setNo, next, done, swap, remove, restOver }: { core: WebApp; e: StrengthExercise; setNo: number
  next?: StrengthExercise; done: (weight: string, reps: number, kind: string | null) => void; swap?: (replacement: string) => void
  remove: () => void; restOver: number | null }) {
  const kinds: [string, string][] = Object.entries(JSON.parse(core.setKindsJson()))
  const [sheet, setSheet] = useState<"card" | "swap" | null>(null)
  const today = e.done.find((d) => d.set === setNo)
  const previous = e.previous.find((d) => d.set === setNo)
  // El peso de partida: el de la última serie de trabajo de hoy; si no hay, el propuesto o el de la última vez
  const lastToday = e.done.filter((d) => d.kind !== "warmup" && d.kind !== "drop").at(-1)
  const startWeight = today ? today.weightKg : lastToday?.weightKg ?? e.weightKg ?? previous?.weightKg ?? null
  const [weight, setWeight] = useState(startWeight == null ? "" : String(startWeight).replace(".", ","))
  // Con el mismo peso, las repeticiones de la última vez; si cambia el peso, el mínimo del rango (progresión doble)
  const [reps, setReps] = useState(today?.reps ?? (previous && previous.weightKg === e.weightKg ? previous.reps : e.repsLow))
  const [kind, setKind] = useState(today?.kind ?? "")
  const w = weight.trim() === "" ? null : parseFloat(weight.replace(",", "."))
  const plates = e.barbell && w != null ? core.plates(weight) : null
  const step = e.timed ? 5 : 1
  const setW = (v: number | null) => setWeight(v == null || v <= 0 ? "" : String(v).replace(".", ","))
  return (
    <>
      <div className="set-dots" aria-hidden="true">
        {Array.from({ length: Math.max(e.sets, e.done.length) }, (_, i) => <span key={i} className={e.done.some((d) => d.set === i + 1) ? "on" : ""} />)}
      </div>
      {!today && restOver != null && <RestOver core={core} end={restOver} />}
      <div className="row">
        {core.figureJson(e.pattern) && <span className="figure-box"><Figure core={core} pattern={e.pattern} /></span>}
        <div className="grow">
          <h2>{e.name}</h2>
          <p className="muted small-text">Serie {setNo} de {Math.max(e.sets, setNo)} · {e.repsLow}–{e.repsHigh} {e.timed ? "segundos" : "repeticiones"}</p>
          {e.original && <p className="muted small">En lugar de {e.original}</p>}
          {e.superset && <p className="muted small">Superserie {e.superset}: alterna sus ejercicios y descansa al acabar la ronda</p>}
          <div className="row">
            {/* El historial va delante en la ficha: el enlace lo dice si ya lo has hecho (R3b C6) */}
            <button className="text" onClick={() => setSheet("card")}>Cómo se hace{e.previous.length > 0 || e.done.length > 0 ? " · Tu historial" : ""}</button>
            {swap && <button className="text" onClick={() => setSheet("swap")}>Cambiar ejercicio</button>}
          </div>
          {sheet && <ExerciseSheet core={core} name={e.name} close={() => setSheet(null)}
            swap={sheet === "swap" && swap ? { original: e.original, choose: (r) => { setSheet(null); swap(r) } } : undefined} />}
          {e.rir != null && <p className="small-text"><strong>{effort(e.rir)}</strong></p>}
        </div>
      </div>
      {e.suggestion && <p className="hint">{e.suggestion}</p>}
      <div className="steppers">
        <div className="stepper">
          <label className="muted small" htmlFor="set-weight">kg</label>
          <input id="set-weight" className="mono stepper-value" inputMode="decimal" placeholder="Sin peso" value={weight}
            onChange={(ev) => setWeight(ev.target.value.replace(/[^\d.,]/g, ""))} />
          <div className="row">
            <button aria-label="Menos peso" onClick={() => setW(w == null ? null : w - 2.5)}>−</button>
            <button aria-label="Más peso" onClick={() => setW((w ?? 0) + 2.5)}>+</button>
          </div>
        </div>
        <div className="stepper">
          <span className="muted small">{e.timed ? "segundos" : "repeticiones"}</span>
          <span className="mono stepper-value" aria-live="polite">{amount(reps, e.timed)}</span>
          <div className="row">
            <button aria-label={`Menos ${e.timed ? "segundos" : "repeticiones"}`} onClick={() => setReps(Math.max(1, reps - step))}>−</button>
            <button aria-label={`Más ${e.timed ? "segundos" : "repeticiones"}`} onClick={() => setReps(Math.min(600, reps + step))}>+</button>
          </div>
        </div>
      </div>
      {plates && <p className="muted small-text">{plates}</p>}
      <Choice label="Tipo de serie" options={[["", "Normal"], ...kinds] as [string, string][]} value={kind} onChange={setKind} />
      <button className="primary" onClick={() => done(weight, reps, kind || null)}>{today ? "Guardar cambio" : "Serie hecha"}</button>
      {today && <button className="text" onClick={remove}>Borrar la serie</button>}
      {!today && previous && <p className="muted small-text">La última vez: {setText(previous, e.timed)}</p>}
      {next && <p className="small-text"><span className="muted">Después: </span><strong>{next.name}</strong></p>}
    </>
  )
}

const secondsLeft = (end: number) => Math.max(0, Math.ceil((end - Date.now()) / 1000))

/**
 * Los segundos que quedan hasta `end`: vuelve a pintar solo a quien lo usa, y una vez por segundo. En otra pestaña, su
 * título dice cuánto queda (R4 P-04 A en la web), sin región viva que lo lea cada segundo (R9).
 */
function useLeft(end: number) {
  const [, setShown] = useState(() => secondsLeft(end))
  useEffect(() => {
    const t = window.setInterval(() => setShown(secondsLeft(end)), 250)
    return () => clearInterval(t)
  }, [end])
  const left = secondsLeft(end)
  useEffect(() => { const title = document.title; return () => { document.title = title } }, [])
  useEffect(() => { document.title = `${clock(left)} · Descanso` }, [left])
  return left
}

/** «Descanso terminado hace 1:40»: al volver a la serie con el descanso ya pasado (R4 P-04); el núcleo dice hasta cuándo. */
function RestOver({ core, end }: { core: WebApp; end: number }) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const t = window.setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(t)
  }, [])
  const text = core.restOverText(Math.floor((now - end) / 1000))
  return text ? <p className="muted small-text">{text}</p> : null
}

function RestBar({ end, total }: { end: number; total: number }) {
  const left = useLeft(end)
  return (
    <div className="rest-bar" role="timer" aria-label="Descanso">
      <strong>Descanso</strong>
      <span className="rest-track"><span style={{ width: `${(left / Math.max(total, 1)) * 100}%` }} /></span>
      <span className="mono">{clock(left)}</span>
    </div>
  )
}

function Rest({ end, total, e, setNo, logged, rate, adjust, skip, remove }: {
  end: number; total: number; e?: StrengthExercise; setNo: number; logged: [StrengthExercise, LoggedSet] | null
  rate: (rir: number) => void; adjust: (s: number) => void; skip: () => void; remove: (ex: StrengthExercise, set: number) => void
}) {
  const left = useLeft(end)
  const r = 52, c = 2 * Math.PI * r
  const last = e && (e.done.find((d) => d.set === setNo) ?? e.previous.find((d) => d.set === setNo))
  const ring = useRef<HTMLDivElement>(null)
  useEffect(() => { ring.current?.focus() }, [])  // «Serie hecha» desaparece: el foco pasa al descanso
  return (
    <>
      <div className="rest-ring" role="timer" aria-label={`Descanso: quedan ${clock(left)}`} tabIndex={-1} ref={ring}>
        <svg viewBox="0 0 120 120" aria-hidden="true">
          <circle cx="60" cy="60" r={r} className="ring-track" />
          <circle cx="60" cy="60" r={r} className="ring-left" strokeDasharray={c} strokeDashoffset={c * (1 - left / Math.max(total, 1))} />
        </svg>
        <div><span className="mono rest-clock">{clock(left)}</span><br /><span className="muted small">descanso de {clock(total)}</span></div>
      </div>
      <div className="row rest-actions">
        <button className="secondary" onClick={() => adjust(-15)}>−15 s</button>
        <button className="secondary" onClick={() => adjust(15)}>+15 s</button>
        <button className="secondary" onClick={skip}>Saltar</button>
      </div>
      {logged && (
        <section className="module ok-module">
          <span className="muted small">{logged[0].name} · serie {logged[1].set} apuntada</span>
          <strong>{setText(logged[1], logged[0].timed)}</strong>
          {/* El camino fijo de «Deshacer», sin límite de tiempo (R4 P-02) */}
          <button className="text" onClick={() => remove(logged[0], logged[1].set)}>Borrar la serie</button>
          {/* Opcional: con lo que te quedaba, Brivel no sube el peso si fuiste más cerca del fallo de lo indicado */}
          {logged[0].rir != null && (
            <fieldset className="rir">
              <legend className="muted small">¿Cuántas más podías hacer?</legend>
              {[0, 1, 2, 3, 4].map((n) => (
                <button key={n} className={`mono${logged[1].rir === n ? " on" : ""}`} aria-pressed={logged[1].rir === n}
                  aria-label={`Me quedaban ${n === 4 ? "4 o más" : n}`} onClick={() => rate(n)}>{n === 4 ? "4+" : n}</button>
              ))}
            </fieldset>
          )}
        </section>
      )}
      {e && (
        <section className="module">
          <span className="muted small">Ahora</span>
          <strong>{e.name} · serie {setNo}</strong>
          {last && <span className="muted small-text">La última vez: {setText(last, e.timed)}</span>}
        </section>
      )}
    </>
  )
}

/** Un ejercicio en la vista Sesión: una fila por serie con la última vez, lo de hoy y la serie actual marcada. */
function SessionRows({ e, isCurrent, currentSet, open, children }: { e: StrengthExercise; isCurrent: boolean; currentSet: number
  open: (n: number) => void; children?: ReactNode }) {
  return (
    <section className="module">
      <div className="row between"><strong>{e.name}</strong><span className="mono muted small">{e.done.length}/{e.sets}</span></div>
      {e.superset && <span className="muted small">Superserie {e.superset}</span>}
      <table className="sets">
        <thead><tr><th>Serie</th><th>Anterior</th><th>{e.timed ? "Peso" : "Kg"}</th><th>{e.timed ? "Seg" : "Reps"}</th><th><span className="sr-only">Hecha</span></th></tr></thead>
        <tbody>
          {Array.from({ length: Math.max(e.sets, e.done.length) }, (_, i) => i + 1).map((n) => {
            const today = e.done.find((d) => d.set === n)
            const before = e.previous.find((d) => d.set === n)
            const cls = today ? "done" : isCurrent && n === currentSet ? "now" : ""
            return (
              <tr key={n} className={cls} onClick={() => open(n)}>
                <td className="mono">
                  <button className="row-open" aria-label={`Abrir la serie ${n}`} onClick={(ev) => { ev.stopPropagation(); open(n) }}>{n}</button>
                  {today?.kind && <span className="muted small" title={KIND_LABEL[today.kind]}> {KIND_SHORT[today.kind]}</span>}
                </td>
                <td className="mono muted">{before ? setText(before, e.timed) : "—"}</td>
                <td><span className="cell mono">{today ? kgText(today.weightKg) : "—"}</span></td>
                <td><span className="cell mono">{today ? amount(today.reps, e.timed) : "—"}</span></td>
                <td><span className="tick"><Icon src={check} size={16} /></span></td>
              </tr>
            )
          })}
        </tbody>
      </table>
      {children}
    </section>
  )
}

function Finished({ other, close }: { other: string[]; close: () => void }) {
  return (
    <section className="module ok-module">
      <div className="row"><Icon src={check} size={22} /><h3>Sesión completa</h3></div>
      <p className="muted small-text">Queda apuntada: la próxima vez Brivel te propone el peso con estas series.</p>
      {other.map((o) => <p key={o} className="muted small-text">{o}</p>)}
      <button className="primary" onClick={close}>Terminar</button>
    </section>
  )
}
