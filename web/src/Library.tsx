// Biblioteca de ejercicios (Library.kt): buscar y filtrar, la ficha de cada uno y cambiar un ejercicio de la sesión
import { Callout, Fold } from "./ProfileParts"
import { useEffect, useMemo, useRef, useState } from "react"
import type { WebApp } from "brivel-shared"
import type { ChartView, ExerciseCard, ExerciseHistory, MyExercise } from "./types"
import type { Act } from "./Today"
import { Figure } from "./Strength"
import { fmt1, Sparkline } from "./Progress"
import { NewExercise } from "./Routines"

/** La cabecera de la ficha: figura, nombre, patrón y material. */
function CardHead({ core, card }: { core: WebApp; card: ExerciseCard }) {
  return (
    <div className="row">
      {core.figureJson(card.figure) && <span className="figure-box"><Figure core={core} pattern={card.figure} /></span>}
      <div className="grow">
        <h2>{card.name}</h2>
        <p className="muted small-text">{[card.patternLabel, card.equipment.join(", "), card.timed ? "por tiempo" : "por repeticiones"].filter(Boolean).join(" · ")}</p>
      </div>
    </div>
  )
}

/** Cómo se hace: zona, músculos y claves de técnica, con su fuente. */
function Technique({ card }: { card: ExerciseCard }) {
  return (
    <>
      {card.muscles.length > 0 && <p className="muted small-text">Zona: {card.zone} · Músculos: {card.muscles.join(", ")}</p>}
      {card.description && <p>{card.description}</p>}
      <ul>{card.cues.map((c) => <li key={c}>{c}</li>)}</ul>
      <p className="muted small source">{card.cueSource}</p>
    </>
  )
}

/** Lo que has hecho en ese ejercicio: la gráfica (1RM estimado o mejor serie), tus marcas y los últimos días. */
function History({ h, core }: { h: ExerciseHistory; core: WebApp }) {
  if (h.days.length === 0) return <><h3>Tu historial</h3><p className="muted small-text">{core.historyEmpty}</p></>
  return (
    <>
      <h3>Tu historial</h3>
      {h.chart && (
        <>
          <div className="row between"><span>{h.chart.label}</span><span className="mono">{fmt1(h.chart.latest)}{h.chart.unit && ` ${h.chart.unit}`}</span></div>
          {/* Con cifras, fechas y nombre para el lector: la misma línea era muda y sin ejes (R7 P3 y P4) */}
          {(() => {
            const view: ChartView = JSON.parse(core.chartViewJson(JSON.stringify(h.chart), 0))
            return (
              <>
                <Sparkline points={h.chart!.points} low={null} high={null} label={view.summary} />
                <span className="trend-dates"><span>{view.fromLabel}</span><span>{view.toLabel}</span></span>
              </>
            )
          })()}
          <p className="muted small">{h.chart.explanation}</p>
        </>
      )}
      {h.records.map((r) => (
        <div key={r.title} className="row between">
          <span>{r.title}{r.date && <span className="muted small"> · {core.dateLabel(r.date)}</span>}</span><span className="mono nowrap">{r.value}</span>
        </div>
      ))}
      <table className="sets">
        <thead><tr><th>Día</th><th>Mejor serie</th><th>Series</th><th>Kilos</th></tr></thead>
        <tbody>
          {h.days.map((d) => (
            <tr key={d.date}><td className="mono nowrap" title={core.dateLabel(d.date)}>{d.date.slice(8)}/{d.date.slice(5, 7)}/{d.date.slice(2, 4)}</td><td className="mono">{d.best}</td><td className="mono">{d.sets}</td>
              <td className="mono">{d.volumeKg > 0 ? Math.round(d.volumeKg) : "—"}</td></tr>
          ))}
        </tbody>
      </table>
    </>
  )
}

/**
 * Elegir ejercicios de la biblioteca, buscando por nombre: uno para el entreno libre (`choose`) o varios a la vez para
 * el editor de rutina (`many`, R3b C3), con casillas y «Añadir 4». La lista se calcula una vez por búsqueda: marcar no
 * la vuelve a pedir (crítica de R10w: abrirla costaba 696 ms con la cuenta llena).
 */
export function ExercisePicker({ core, close, choose, many }: { core: WebApp; close: () => void
  choose?: (name: string) => void; many?: (names: string[]) => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => { dialog.current?.showModal() }, [])
  const [query, setQuery] = useState("")
  const [mine, setMine] = useState(false)
  const [picked, setPicked] = useState<string[]>([])
  const owned: string[] = useMemo(() => JSON.parse(core.myEquipmentJson()), [core])
  const found: ExerciseCard[] = useMemo(() => JSON.parse(core.libraryByZoneJson(query, null, null, mine)), [core, query, mine])
  const title = many ? "Añadir ejercicios" : "Añadir ejercicio"
  return (
    <dialog ref={dialog} className="sheet" onClose={close} aria-label={title}>
      <h2>{title}</h2>
      <label className="field">Buscar
        <input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Sentadilla, remo, espalda…" />
      </label>
      {owned.length > 0 && (
        <label className="check"><input type="checkbox" checked={mine} onChange={(e) => setMine(e.target.checked)} /> Solo con mi material</label>
      )}
      <p className="muted small-text">{found.length} ejercicios{found.length > PICK ? `: escribe para acotar (se ven ${PICK})` : ""}</p>
      {found.slice(0, PICK).map((c) => many
        ? (
          <label key={c.name} className="check pick">
            <input type="checkbox" checked={picked.includes(c.name)}
              onChange={() => setPicked(picked.includes(c.name) ? picked.filter((n) => n !== c.name) : [...picked, c.name])} />
            <Figure core={core} pattern={c.figure} size={36} />
            <span className="grow">{c.name}<span className="muted small"> · {c.patternLabel}</span></span>
          </label>
        )
        : (
          <button key={c.name} className="row option" onClick={() => choose?.(c.name)}>
            {core.figureJson(c.figure) && <span className="figure-box"><Figure core={core} pattern={c.figure} size={36} /></span>}
            <span className="grow">{c.name}<span className="muted small"> · {c.patternLabel}</span></span>
          </button>
        ))}
      {many
        ? (
          <div className="row picker-bar">
            <button className="secondary" onClick={close}>Cancelar</button>
            <span className="sr-only" aria-live="polite">{picked.length === 1 ? "1 marcado" : `${picked.length} marcados`}</span>
            <button className="primary grow" disabled={picked.length === 0} onClick={() => many(picked)}>{picked.length ? `Añadir ${picked.length}` : "Añadir"}</button>
          </div>
        )
        : <button className="secondary" onClick={close}>Cancelar</button>}
    </dialog>
  )
}

const PICK = 40

/**
 * La ficha en un diálogo. Con `swap`, también los ejercicios por los que se puede cambiar (mismo patrón) y, si ya es
 * un cambio, volver al del plan.
 */
export function ExerciseSheet({ core, name, close, swap }: { core: WebApp; name: string; close: () => void
  swap?: { original: string | null; choose: (replacement: string) => void } }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => { dialog.current?.showModal() }, [])
  const json = core.exerciseCardJson(name)
  const card: ExerciseCard | null = json ? JSON.parse(json) : null
  const options: ExerciseCard[] = swap ? JSON.parse(core.swapOptionsJson(swap.original ?? name)) : []
  const history: ExerciseHistory | null = swap ? null : JSON.parse(core.exerciseHistoryJson(name))
  const done = (history?.days.length ?? 0) > 0
  return (
    <dialog ref={dialog} className="sheet" onClose={close} aria-label={swap ? "Cambiar ejercicio" : "Ficha del ejercicio"}>
      {card && <CardHead core={core} card={card} />}
      {/* Si ya lo has hecho, tu historial va delante y la técnica se pliega (R3b C6) */}
      {history && done && <History core={core} h={history} />}
      {card && (done ? <Fold title="Cómo se hace" line={card.zone || null}><Technique card={card} /></Fold> : <Technique card={card} />)}
      {history && !done && <History core={core} h={history} />}
      {swap && (
        <>
          <h3>Cambiar por</h3>
          {swap.original && <button className="secondary" onClick={() => swap.choose(swap.original!)}>Volver a {swap.original}</button>}
          {options.filter((o) => o.name !== name).map((o) => (
            <button key={o.name} className="row option" onClick={() => swap.choose(o.name)}>
              {core.figureJson(o.figure) && <span className="figure-box"><Figure core={core} pattern={o.figure} size={36} /></span>}
              <span className="grow">{o.name}<span className="muted small"> · {o.equipment.join(", ")}</span></span>
            </button>
          ))}
          <p className="muted small">El cambio vale desde esta sesión; las anteriores siguen con el que hiciste.</p>
        </>
      )}
      <button className="primary" onClick={close}>Cerrar</button>
    </dialog>
  )
}

const PAGE = 60
const MY = 5  // «Tus ejercicios»: los 5 más recientes; los demás, buscando

/** En Entrenar: tus ejercicios, todos los demás con búsqueda y filtros de zona y de material, y el material que tienes. */
export function LibraryCard({ core, act }: { core: WebApp; act: Act }) {
  const [query, setQuery] = useState("")
  const [zone, setZone] = useState("")
  const [equipment, setEquipment] = useState("")
  const [mine, setMine] = useState(false)
  const [owned, setOwned] = useState<string[]>(() => JSON.parse(core.myEquipmentJson()))
  const [limit, setLimit] = useState(PAGE)
  const [shown, setShown] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)
  const tags: string[] = JSON.parse(core.equipmentJson())
  const filtered = query.trim() !== "" || zone !== "" || equipment !== "" || mine
  const myExercises: MyExercise[] = filtered ? [] : JSON.parse(core.myExercisesJson()).slice(0, MY)
  const list: ExerciseCard[] = JSON.parse(core.libraryByZoneJson(query, zone || null, equipment || null, mine))
  const filter = <T,>(set: (v: T) => void) => (v: T) => { set(v); setLimit(PAGE) }
  const toggle = (t: string) => {
    const next = owned.includes(t) ? owned.filter((o) => o !== t) : [...owned, t]
    core.setEquipmentJson(JSON.stringify(next))
    setOwned(JSON.parse(core.myEquipmentJson()))
  }
  return (
    <section className="module">
      <label className="field">Buscar
        <input type="search" value={query} onChange={(e) => filter(setQuery)(e.target.value)} placeholder="Sentadilla, remo, espalda…" />
      </label>
      <div className="chips scroll" role="group" aria-label="Zona">
        {["", ...(JSON.parse(core.zonesJson()) as string[])].map((z) => (
          <button key={z || "todas"} className="chip" aria-pressed={zone === z} onClick={() => filter(setZone)(z)}>{z || "Todas"}</button>
        ))}
      </div>
      <div className="chips scroll" role="group" aria-label="Material">
        {owned.length > 0 && <button className="chip" aria-pressed={mine} onClick={() => filter(setMine)(!mine)}>Mi material</button>}
        {tags.map((t) => (
          <button key={t} className="chip" aria-pressed={equipment === t} onClick={() => filter(setEquipment)(equipment === t ? "" : t)}>{t}</button>
        ))}
      </div>
      {/* Lo que tienes, arriba: el plan solo te propone variantes que puedas hacer con ello (el peso corporal siempre cuenta) */}
      <Fold title="Tu material" line={owned.length ? owned.join(", ") : "Solo tu peso"}>
        <div className="chips">
          {tags.filter((t) => t !== "peso corporal").map((t) => (
            <button key={t} className="chip" aria-pressed={owned.includes(t)} onClick={() => toggle(t)}>{t}</button>
          ))}
        </div>
      </Fold>
      {/* Lo que ya has hecho, a un toque: su ficha abre con tu historial delante (R3b C6) */}
      {myExercises.length > 0 && (
        <>
          <h2 className="settings-title">Tus ejercicios</h2>
          {myExercises.map((m) => (
            <button key={m.name} className="row option" onClick={() => setShown(m.name)}>
              <span className="grow">{m.name}<span className="muted small"> · última vez: {core.dateLabel(m.last).toLowerCase()}</span></span>
            </button>
          ))}
          <h2 className="settings-title">Todos</h2>
        </>
      )}
      <p className="muted small-text" aria-live="polite">{list.length} ejercicios</p>
      {list.length === 0 && query.trim() !== "" && (
        <Callout title={`Ningún ejercicio con «${query.trim()}»`} text="Si lo haces y no está en la biblioteca, créalo: luego lo añades a tus rutinas y entrenos."
          action={`Nuevo ejercicio «${query.trim()}»`} onAction={() => setCreating(true)} />
      )}
      {list.slice(0, limit).map((c) => (
        <button key={c.name} className="row option" onClick={() => setShown(c.name)}>
          {core.figureJson(c.figure) && <span className="figure-box"><Figure core={core} pattern={c.figure} size={36} /></span>}
          <span className="grow">{c.name}<span className="muted small"> · {c.patternLabel}</span></span>
        </button>
      ))}
      {list.length > limit && <button className="secondary" onClick={() => setLimit(limit + PAGE)}>Ver más</button>}
      {shown && <ExerciseSheet core={core} name={shown} close={() => setShown(null)} />}
      {creating && <NewExercise core={core} act={act} name={query.trim()} close={() => setCreating(false)} />}
    </section>
  )
}
