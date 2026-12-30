import { useEffect, useRef, useState, type ReactNode } from "react"
import { WebApp } from "brivel-shared"
import type { DayView, DoneActivity, MoveSheet, PlanItem, Readiness, Reason, TodayScreen, Tone } from "./types"
import { StrengthActions } from "./StrengthFlow"
import { sendToWatch } from "./garmin"
import { Callout, Rescate, Segmented } from "./ProfileParts"
import { TodayWidgets } from "./Widgets"
import { cambiar, ir, rutaActividad, useRuta, volver } from "./ruta"
import running from "../../iosApp/iosApp/Assets.xcassets/sport_running.imageset/sport_running.svg"
import cycling from "../../iosApp/iosApp/Assets.xcassets/sport_cycling.imageset/sport_cycling.svg"
import swimming from "../../iosApp/iosApp/Assets.xcassets/sport_swimming.imageset/sport_swimming.svg"
import walking from "../../iosApp/iosApp/Assets.xcassets/sport_walking.imageset/sport_walking.svg"
import strength from "../../iosApp/iosApp/Assets.xcassets/sport_strength.imageset/sport_strength.svg"
import stateOk from "../../iosApp/iosApp/Assets.xcassets/state_ok.imageset/state_ok.svg"
import stateCaution from "../../iosApp/iosApp/Assets.xcassets/state_caution.imageset/state_caution.svg"
import stateRest from "../../iosApp/iosApp/Assets.xcassets/state_rest.imageset/state_rest.svg"
import check from "../../iosApp/iosApp/Assets.xcassets/check.imageset/check.svg"
import { chevronLeft, chevronRight } from "./icons"

export const SPORT_ICON: Record<string, string> = { running, cycling, swimming_pool: swimming, swimming_open: swimming, walking, strength }
const STATE: Record<Tone, [string, string]> = { OK: ["ok", stateOk], CAUTION: ["caution", stateCaution], REST: ["rest", stateRest] }

/** Si la pantalla es de ordenador (el mismo corte que styles.css). */
export function useWide() {
  const query = "(min-width: 900px)"
  const [wide, setWide] = useState(() => matchMedia(query).matches)
  useEffect(() => {
    const m = matchMedia(query)
    const on = () => setWide(m.matches)
    m.addEventListener("change", on)
    return () => m.removeEventListener("change", on)
  }, [])
  return wide
}

/** Elegir otro objetivo: la pregunta encima (App.tsx), sin borrar el que hay hasta guardar otro; «Atrás» lo deja igual (R3c P1). */
export const changeGoal = () => ir("/perfil/objetivo/cambiar")

/**
 * Ejecuta una acción del núcleo y vuelve a pintar; si falla, enseña su texto (como el aviso de las apps). Si el núcleo la
 * puede deshacer, el aviso es el suyo, con «Deshacer» (App.tsx); si no, el texto que devuelva f o `success`.
 */
export type Act = (f: () => void | string, success?: string) => void

// Los SVG de iOS son plantillas en negro: como máscara toman el color del texto
export const Icon = ({ src, label, size = 20 }: { src: string; label?: string; size?: number }) => (
  <span className="icon" role={label ? "img" : undefined} aria-label={label} aria-hidden={label ? undefined : true}
    style={{ width: size, height: size, maskImage: `url("${src}")`, WebkitMaskImage: `url("${src}")` }} />
)


/** Motivo con su etiqueta de evidencia: se toca para ver qué significa. */
function ReasonRow({ core, reason, tone = "caution" }: { core: WebApp; reason: Reason; tone?: string }) {
  const [open, setOpen] = useState(false)
  return (
    <div className="reason">
      <span className={`bar ${tone}`} />
      <div>
        <p>{reason.text}</p>
        {reason.evidence && (
          <button className="tag" aria-expanded={open} onClick={() => setOpen(!open)}><span>{reason.evidence}</span></button>
        )}
        {open && reason.evidence && <p className="muted small">{core.evidenceMeaning(reason.evidence)}</p>}
      </div>
    </div>
  )
}

// Del 1 al 5, con el mismo selector que el Perfil
const RATINGS: [string, string][] = [1, 2, 3, 4, 5].map((n) => [String(n), n === 1 ? "1 mal" : n === 5 ? "5 bien" : String(n)])

/**
 * El check-in dentro de «Tu cuerpo hoy» (R3a P1, opción B): sin datos de cómo has dormido, para qué sirven las tres
 * preguntas y «Responder 3 preguntas»; respondidas, lo respondido y «Cambiar mis respuestas» (UX-R03A-012). El texto de
 * cada caso sale del núcleo (readinessNote), sin «ajustado» si nada lo ajustó (UX-R01-002).
 */
function CheckIn({ core, act, screen }: { core: WebApp; act: Act; screen: TodayScreen }) {
  const start: Readiness = screen.readinessAnswers ?? { sleep: 3, energy: 3, soreness: 3 }
  const [answers, setAnswers] = useState<Readiness | null>(null)  // abiertas: lo que se está eligiendo
  const questions = [["sleep", "Sueño"], ["energy", "Energía"], ["soreness", "Agujetas o molestias"]] as const
  const canAsk = screen.askReadiness || screen.readinessAnswers != null
  return (
    <>
      {screen.readinessNote && <p className="small-text">{screen.readinessNote}</p>}
      {canAsk && !answers && (
        <button className={screen.askReadiness ? "secondary" : "text"} onClick={() => setAnswers(start)}>
          {screen.askReadiness ? "¿Cómo has dormido? 3 preguntas" : "Cambiar mis respuestas"}
        </button>
      )}
      {answers && (
        <div className="stack">
          {questions.map(([key, label]) => (
            <div key={key} className="stack tight">
              <span>{label}</span>
              <Segmented options={RATINGS} selected={String(answers[key])} label={label}
                onSelect={(v) => setAnswers({ ...answers, [key]: Number(v) })} />
            </div>
          ))}
          <div className="row wrap">
            <button className="primary" onClick={() => { act(() => core.answerReadiness(answers.sleep, answers.energy, answers.soreness)); setAnswers(null) }}>
              Ajustar hoy
            </button>
            <button className="secondary" onClick={() => setAnswers(null)}>Cancelar</button>
          </div>
        </div>
      )}
    </>
  )
}

/** «Enviar al reloj» con su espera a la vista: «Enviando…» mientras va (R3a P7, crítica de R10w), y el aviso al acabar. */
function SendToWatch({ core, sport, synced }: { core: WebApp; sport: string; synced: (m: string | null) => void }) {
  const [sending, setSending] = useState(false)
  const send = () => {
    if (sending) return
    setSending(true)
    sendToWatch(core, sport).then(() => synced(core.watchSentText), (e) => synced(core.errorText(e, "watch")))
      .finally(() => setSending(false))
  }
  return <button className="text" aria-disabled={sending} onClick={send}>{sending ? "Enviando…" : "Enviar al reloj"}</button>
}

/**
 * La hoja «Mover» (R3a P4; decisión 10 del director): todos los días que quedan de la semana, también los ocupados por
 * una sesión del mismo deporte («Intercambiar») y, sin botón y con su motivo, los que no se pueden elegir. Lo que hace lo
 * dice el aviso, con «Deshacer» (T2).
 */
export function MoveDialog({ core, act, date, slot, close }: { core: WebApp; act: Act; date: string; slot: string; close: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const sheet: MoveSheet = JSON.parse(core.moveSheetJson(date, slot))
  useEffect(() => {
    ref.current?.showModal()
    ref.current?.querySelector<HTMLElement>("h2")?.focus()  // el lector empieza por lo que se está moviendo (R9)
  }, [])
  // Cerrar el diálogo devuelve el foco a «Moverla a otro día»; desde ahí sigue el aviso (App.tsx, successors)
  const pick = (to: string) => { ref.current?.close(); act(() => core.moveSession(date, slot, to)) }
  return (
    <dialog className="sheet" ref={ref} onClose={close} aria-labelledby="mover-titulo">
      <div className="row"><h2 className="grow" id="mover-titulo" tabIndex={-1}>{sheet.title}</h2><button className="secondary" onClick={() => ref.current?.close()}>Cancelar</button></div>
      <p className="muted small-text">{sheet.text}</p>
      <ul className="move-days">
        {sheet.days.map((d) => (
          <li key={d.date} className={d.action ? "move-day" : "move-day off"}>
            <span className="grow"><strong>{d.day}</strong><br /><span className="muted small-text">{d.note}</span></span>
            {d.action && <button className="text" aria-label={`${d.action}: ${d.day}`} onClick={() => pick(d.date)}>{d.action}</button>}
          </li>
        ))}
      </ul>
    </dialog>
  )
}

/** «¿Tienes reloj?» cerrada (o con otra fuente que no envía): una línea en el detalle de hoy, a la conexión (decisión 7). */
function ConnectLine({ core }: { core: WebApp }) {
  return <button className="text" onClick={() => ir(core.connectRoute)}>{core.connectLine}</button>
}

export const localToday = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}` }

/** La cabecera de toda tarjeta de sesión: icono, deporte, «Hecha» y minutos. La usan lo planificado y lo hecho fuera del plan. */
function CardHead({ core, sport, label, title, done, minutes }:
  { core: WebApp; sport: string; label: string; title?: string; done: boolean; minutes: number }) {
  return (
    <div className="row">
      <span className="badge"><Icon src={SPORT_ICON[sport] ?? strength} label={core.sportLabel(sport)} /></span>
      {/* En Hoy, el nombre de la sesión en la cabecera, sin repetir antes el deporte: lo dice el icono (Gabriel, 2026-12-29) */}
      {title ? <h2 className="grow">{title}</h2> : <span className="sport">{label}</span>}
      {done && <span className="hecha"><Icon src={check} size={18} />Hecha</span>}
      <span className="nowrap"><span className="mono big">{minutes}</span><span className="mono muted small-text">&nbsp;min</span></span>
    </div>
  )
}

/** Abre el detalle de una actividad hecha: un control de 44 px con su flecha, el mismo en todas las pantallas. */
function OpenActivity({ id, title }: { id: string; title: string }) {
  return <button className="secondary open-activity" aria-label={`Ver la actividad: ${title}`} onClick={() => ir(rutaActividad(id))}>
    Ver la actividad<Icon src={chevronRight} size={18} /></button>
}

/**
 * Lo hecho que no cuenta por ninguna sesión del plan, con la misma tarjeta que una sesión planificada y hecha (mismo
 * icono, título, cifras, «Hecha» y subtítulo): como mucho cambia una palabra del subtítulo («Fuera del plan»).
 */
export function DoneCard({ core, a, compact }: { core: WebApp; a: DoneActivity; compact?: boolean }) {
  return (
    <section className={`module done${compact ? " compact" : ""}`} aria-label={a.title}>
      <CardHead core={core} sport={a.sport} label={core.sportLabel(a.sport)} title={compact ? a.title : undefined} done minutes={a.minutes} />
      {!compact && <h2>{a.title}</h2>}
      {compact
        ? <p className="muted">{a.detail ?? ""}</p>
        : a.detail && <div className="target"><span className="mono actual">{a.detail}</span></div>}
      {a.subtitle && <p className="muted small-text">{a.subtitle}</p>}
      {a.id && (compact
        ? <div className="row wrap"><span className="grow" />
            <button className="text" onClick={() => ir(rutaActividad(a.id!))}>Detalles<Icon src={chevronRight} size={18} /></button></div>
        : <OpenActivity id={a.id} title={a.title} />)}
    </section>
  )
}

function SessionCard({ core, item, done, children }: { core: WebApp; item: PlanItem; done: boolean; children?: ReactNode }) {
  const label = core.sportLabel(item.sport)
  return (
    <section className={`module${done ? " done" : ""}`}>
      <CardHead core={core} sport={item.sport} label={item.chosen ? `${label} · elegida por ti` : label} done={done} minutes={item.doneMin ?? item.durationMin} />
      <h2>{item.title}</h2>
      {/* La cifra manda (2026-11-18): ritmo, vatios o pulso en grande; sin datos aún, cómo saber si vas bien */}
      {/* Hecha con una actividad: sus datos mandan; lo planificado queda debajo, en pequeño */}
      {item.doneDetail
        ? <div className="target"><span className="mono actual">{item.doneDetail}</span>
            <span className="muted small-text">Planificado: {item.durationMin} min{item.target ? ` a ${item.target}` : ""}</span></div>
        : item.target
        ? <div className="target"><span className="mono">{item.target}</span>{item.targetNote && <strong>{item.targetNote}</strong>}</div>
        : <p className="muted">{item.hint}</p>}
      {item.doneNote && <p className="muted small-text">{item.doneNote}</p>}
      {item.doneId && <OpenActivity id={item.doneId} title={item.title} />}
      {item.steps.length > 0 && (
        <ul className="steps">
          {item.steps.map((s, i) => (
            <li key={i}>
              <span className="zone" style={{ background: `var(--${s.intensityZone.toLowerCase()}, var(--chip))`, color: s.intensityZone === "Z6" ? "var(--on-z6)" : undefined }}>{s.intensityZone}</span>
              <span className="step">
                <strong>{s.name.charAt(0).toUpperCase() + s.name.slice(1)}</strong>
                {s.target && <span className="mono muted small">{s.target}</span>}
                {item.testKind && s.detail && <span className="muted small">{s.detail}</span>}
              </span>
              <span className="mono muted">{s.lengthText}</span>
            </li>
          ))}
        </ul>
      )}
      {item.exercises.map((e) => <p key={e}>{e}</p>)}
      {item.notes && <p className="muted small-text">{item.notes}</p>}
      {children}
    </section>
  )
}

const isDone = (day: DayView, item: PlanItem) => day.doneSports.includes(item.slot) || day.doneSports.includes(item.sport)

/** La semana en tres cifras (Gabriel, 2026-12-29): cardio, fuerza y qué toca mañana; las escribe el núcleo. */
function Figures({ figures }: { figures: TodayScreen["figures"] }) {
  if (!figures.length) return null
  return (
    <ul className="figures" aria-label="Tu semana en cifras">
      {figures.map((f) => (
        <li key={f.label}>
          <span className="sr-only">{f.spoken}</span>
          <span aria-hidden="true" className="muted small">{f.label}</span>
          <strong aria-hidden="true">{f.value}</strong>
          <span aria-hidden="true" className="muted small">{f.note}</span>
        </li>
      ))}
    </ul>
  )
}

/** La sesión de hoy, compacta: el detalle se abre con «Detalles» (en el ordenador, a la derecha). */
function CompactSession({ core, day, item, brief, act, openStrength, wide, selected, open, synced }:
  { core: WebApp; day: DayView; item: PlanItem; brief?: string; act: Act; openStrength: (date: string) => void; wide: boolean; selected: boolean; open: () => void
    synced: (m: string | null) => void }) {
  const done = isDone(day, item)
  const label = core.sportLabel(item.sport)
  const strengthToday = item.sport === "strength" && day.date <= localToday()
  return (
    <section className={`module compact${done ? " done" : ""}${selected ? " selected" : ""}`} aria-label={item.title}>
      <CardHead core={core} sport={item.sport} label={label} title={item.title} done={done} minutes={item.doneMin ?? item.durationMin} />
      <p className="muted small-text">{brief ?? item.doneDetail ?? item.target ?? item.hint}</p>
      {item.chosen && <p className="muted small-text">Elegida por ti</p>}
      {item.doneNote && <p className="muted small-text">{item.doneNote}</p>}
      {/* En el ordenador las acciones van en el detalle de la derecha; en el móvil, aquí lo de todos los días */}
      {!wide && strengthToday && (
        <StrengthActions core={core} act={act} date={day.date} openStrength={openStrength} half />
      )}
      <div className="row wrap">
        {!wide && !done && !strengthToday && <button className="text" onClick={() => act(() => core.markDone(day.date, item.sport))}>La he hecho</button>}
        {/* A la vista, con un toque: con Garmin conectado (en la web, el único destino) y sin hacer (R3a P7) */}
        {!wide && !done && day.isToday && core.garminConnected && <SendToWatch core={core} sport={item.sport} synced={synced} />}
        <span className="grow" />
        <button className="text" aria-expanded={wide ? selected : undefined} onClick={open}>Detalles<Icon src={chevronRight} size={18} /></button>
      </div>
    </section>
  )
}

/** Las sesiones de hoy con sus acciones: hecha, cambiar de deporte, apuntar fuerza, hoy no puedo (DayContent de Android). */
export function DayContent({ core, day, act, openStrength, synced, only }:
  { core: WebApp; day: DayView; act: Act; openStrength: (date: string) => void; synced?: (m: string | null) => void; only?: string }) {
  const [openSlot, setOpenSlot] = useState<string | null>(null)
  const [movingSlot, setMovingSlot] = useState<string | null>(null)  // la hoja «Mover» abierta para esa sesión
  const changeable = core.canChangeDay(day.date)
  return (
    <>
      {day.items.length === 0 && changeable && (
        <section className="module">
          <button className="secondary" onClick={() => act(() => core.preferTrain(day.date))}>Prefiero entrenar hoy</button>
        </section>
      )}
      {!day.isToday && day.items.length === 0 && day.note && <p className="muted">{day.note}</p>}
      <div className="sessions">
      {day.items.filter((item) => only == null || item.slot === only).map((item) => {
        const done = day.doneSports.includes(item.slot) || day.doneSports.includes(item.sport)
        const open = openSlot === item.slot
        const strengthNow = item.sport === "strength" && day.date <= localToday()
        return (
          <SessionCard key={item.slot} core={core} item={item} done={done}>
            <div className={strengthNow ? "row wrap" : "row"}>
              {/* Fuerza: «Entrenar ahora», serie a serie, o «Ya la he hecho», en una lista */}
              {strengthNow && <StrengthActions core={core} act={act} date={day.date} openStrength={openStrength} />}
              {!done && !strengthNow && (
                <button className="primary grow"
                  onClick={() => act(() => core.markDone(day.date, item.sport))}>La he hecho</button>
              )}
              {/* El camino sin prisa para quitar «La he hecho», además del «Deshacer» del aviso (R4 P-02) */}
              {done && core.isMarkedDone(day.date, item.sport) && (
                <button className="text" onClick={() => act(() => core.unmarkDone(day.date, item.sport))}>No la hice</button>
              )}
              {!done && !day.isPast && item.alternatives.length > 0 && (
                <button className="secondary" aria-expanded={open} onClick={() => setOpenSlot(open ? null : item.slot)}>{open ? "Cerrar" : "Cambiar"}</button>
              )}
            </div>
            {item.movedFrom && <p className="muted small-text">La has movido aquí desde el {core.dateLabel(item.movedFrom).toLowerCase()}.</p>}
            {/* La hoja dice también por qué no se puede elegir un día (UX-R01-008): sale aunque no quede ninguno */}
            {!done && !day.isPast && (
              <button className="text" aria-haspopup="dialog" onClick={() => setMovingSlot(item.slot)}>Moverla a otro día</button>
            )}
            {movingSlot === item.slot && <MoveDialog core={core} act={act} date={day.date} slot={item.slot} close={() => setMovingSlot(null)} />}
            {open && item.alternatives.map((alt) => (
              <div className="row" key={alt.sport}>
                <span className="badge small-badge"><Icon src={SPORT_ICON[alt.sport] ?? strength} label={core.sportLabel(alt.sport)} size={18} /></span>
                <span className="grow">{alt.title} · {alt.durationMin} min</span>
                <button className="text" onClick={() => { act(() => core.chooseAlternative(day.date, item.slot, alt.sport)); setOpenSlot(null) }}>Haré esta</button>
              </div>
            ))}
            {synced && day.isToday && !done && (core.garminConnected
              ? <SendToWatch core={core} sport={item.sport} synced={synced} />
              : !core.connectInvite && <ConnectLine core={core} />)}
            {item.testKind && (day.isToday || day.isPast) && <TestResult core={core} act={act} date={day.date} kind={item.testKind} />}
            {item.chosen && <button className="text" onClick={() => act(() => core.clearChoice(day.date))}>Volver a la planificada</button>}
          </SessionCard>
        )
      })}
      </div>
      {day.adjustments.length > 0 && day.reasons.map((r, i) => <ReasonRow key={i} core={core} reason={r} tone="ok" />)}
      {changeable && day.items.length > 0 && (
        <button className="text muted" onClick={() => act(() => core.cannotTrain(day.date))}>Hoy no puedo entrenar</button>
      )}
    </>
  )
}

/** Privacidad, términos y código fuente (AGPL): el pie, solo en la portada (R3c P6, opción A). */
export function Footer() {
  return (
    <footer className="legal">
      <a href="/privacidad">Privacidad</a>
      <a href="/terminos">Términos</a>
      <a href="https://github.com/brivelapp/brivel">Código fuente</a>
    </footer>
  )
}

interface Race { name: string; sport: string; date: string; priority: string; distanceKm: number | null; trail: boolean }

/** Carreras preparatorias (B o C) antes de la principal: el plan afina unos días antes y recupera después. Como en las apps. */
export function OtherRaces({ core, act }: { core: WebApp; act: Act }) {
  const mainJson = core.mainRaceJson()
  const main: Race | null = mainJson ? JSON.parse(mainJson) : null
  const blank = (): Race => ({ name: "", sport: main?.sport ?? "running", date: "", priority: "C", distanceKm: null, trail: false })
  const [adding, setAdding] = useState(false)
  const [race, setRace] = useState<Race>(blank)
  if (!main) return null
  const others: Race[] = JSON.parse(core.otherRacesJson())
  const today = new Date().toISOString().slice(0, 10)
  return (
    <details className="module">
      <summary><strong>Otras carreras antes de {main.name}</strong>{others.length > 0 && <span className="muted"> · {others.length}</span>}</summary>
      {others.map((r) => (
        <div className="row" key={r.date}>
          <span className="grow">{r.name}<br /><span className="muted small-text">{core.dateLabel(r.date)} · {r.priority === "B" ? "importante" : "de preparación"}</span></span>
          <button className="text" onClick={() => act(() => core.removeRace(r.date))}>Quitar</button>
        </div>
      ))}
      {adding ? (
        <form className="stack" onSubmit={(e) => { e.preventDefault(); act(() => { core.addRace(JSON.stringify(race)); setAdding(false); setRace(blank()) }, "Carrera añadida") }}>
          <label className="field">Nombre de la carrera<input value={race.name} onChange={(e) => setRace({ ...race, name: e.target.value })} /></label>
          <label className="field">Fecha<input type="date" min={today} max={main.date} value={race.date} onChange={(e) => setRace({ ...race, date: e.target.value })} /></label>
          <Segmented options={[["B", "Importante"], ["C", "De preparación"]]} selected={race.priority} onSelect={(priority) => setRace({ ...race, priority })} label="Prioridad" />
          <div className="row wrap"><button className="primary" type="submit">Añadir</button><button className="secondary" type="button" onClick={() => setAdding(false)}>Cancelar</button></div>
        </form>
      ) : (
        <>
          <p className="muted small-text">El plan afina unos días antes de cada una y te deja recuperar después. Elige importante (B) o de preparación (C).</p>
          <button className="secondary" onClick={() => setAdding(true)}>Añadir otra carrera</button>
        </>
      )}
    </details>
  )
}

/** Quien empieza: cómo fue su última carrera. Con las fáciles, Brivel aprende su ritmo suave (sin test). */
function RateRun({ core, act, run }: { core: WebApp; act: Act; run: NonNullable<TodayScreen["rateRun"]> }) {
  return (
    <section className="module">
      <h2 className="section-title">{run.question}</h2>
      {run.source && <p className="muted small source">{run.source}</p>}
      <p className="mono">{run.detail}</p>
      <div className="row wrap" role="group" aria-label={run.question}>
        {core.efforts.map((e) => <button key={e} className="secondary" onClick={() => act(() => core.rateRun(run.id, e))}>{core.effortLabel(e)}</button>)}
      </div>
      <p className="muted small-text">{run.note}</p>
    </section>
  )
}

/** El resultado de un test de campo: con él, cada sesión lleva su ritmo, sus vatios o su pulso. */
function TestResult({ core, act, date, kind }: { core: WebApp; act: Act; date: string; kind: string }) {
  const [open, setOpen] = useState(false)
  const [main, setMain] = useState("")
  const [hr, setHr] = useState("")
  const [mainLabel, hrLabel] = core.testFields(kind)
  if (!open) return <button className="primary" onClick={() => { setMain(""); setHr(""); setOpen(true) }}>Apuntar el resultado</button>
  return (
    <form className="stack" onSubmit={(e) => { e.preventDefault(); act(() => { core.saveTestResult(date, kind, main, hr || null); setOpen(false) }, "Hecho: tus sesiones ya llevan cifras") }}>
      <label className="field">{mainLabel}<input value={main} inputMode="decimal" onChange={(e) => setMain(e.target.value)} /></label>
      {hrLabel && <label className="field">{hrLabel}<input value={hr} inputMode="numeric" onChange={(e) => setHr(e.target.value.replace(/\D/g, ""))} /></label>}
      <div className="row wrap"><button className="primary" type="submit">Guardar</button><button className="secondary" type="button" onClick={() => setOpen(false)}>Cancelar</button></div>
    </form>
  )
}

/** Sin plan y sin rutina hoy: la próxima, tus rutinas para hacer una hoy o «Entrenar sin rutina»; sin rutinas, crear la primera. */
function NoRoutineToday({ core, next, act, openStrength }:
  { core: WebApp; next: string | null; act: Act; openStrength: (date: string) => void }) {
  const routines: { id: string; name: string }[] = JSON.parse(core.routinesJson())
  const start = (id: string | null) => act(() => openStrength(core.startWorkout(id)))
  if (routines.length === 0) return (
    <section className="module">
      <h3>Empieza por tu rutina</h3>
      <p className="muted">Apunta sus ejercicios y los días que la haces. Esos días te saldrá aquí, lista para empezar, y Brivel guardará cada serie.</p>
      {/* Abre el editor, no Entrenar (R3b C3: dos toques menos) */}
      <button className="primary" onClick={() => ir("/entrenar/rutinas/nueva")}>Nueva rutina</button>
      <button className="secondary" onClick={() => start(null)}>{core.noRoutineAction}</button>
    </section>
  )
  return (
    <section className="module">
      <h3>Hoy no te toca rutina</h3>
      {next && <p className="muted">{next}. {core.noRoutineToday}</p>}
      {routines.map((r) => <button key={r.id} className="secondary" onClick={() => start(r.id)}>Empezar «{r.name}»</button>)}
      <button className="secondary" onClick={() => start(null)}>{core.noRoutineAction}</button>
    </section>
  )
}

/** Hoy: el estado, la sesión y la semana. La portada, la bienvenida y el pie van en App.tsx. */
export function Today({ core, act, synced, openStrength }:
  { core: WebApp; act: Act; synced: (m: string | null) => void; openStrength: (date: string) => void }) {
  const screen: TodayScreen = JSON.parse(core.todayJson())
  const [tone, stateIcon] = STATE[screen.tone]
  const [why, setWhy] = useState(false)
  const wide = useWide()
  const ruta = useRuta()
  const editing = ruta === "/hoy/editar"  // «Editar Hoy»: su propia entrada de historial, así que el atrás sale del modo
  const editButton = useRef<HTMLButtonElement>(null)
  const wasEditing = useRef(editing)
  useEffect(() => {  // al salir el foco vuelve a «Editar» (después de lo que pone llegar(): el título)
    if (wasEditing.current && !editing) editButton.current?.focus({ preventScroll: true })
    wasEditing.current = editing
  }, [editing])
  const detail = ruta.startsWith("/hoy/sesion/") ? ruta.slice(12) : null  // la sesión abierta con «Detalles»
  const items = screen.day.items
  // En el ordenador el detalle va siempre a la derecha (decidido el 2026-11-23): de la elegida o, si no, de la primera
  const selected = items.some((i) => i.slot === detail) ? detail : wide ? items[0]?.slot ?? null : null
  if (!wide && selected) return (
    <main>
      <div className="row">
        <button className="back" aria-label="Volver a Hoy" onClick={() => volver("/hoy")}><Icon src={chevronLeft} size={24} /></button>
        <h1 className="grow">{items.find((i) => i.slot === selected)?.title}</h1>
      </div>
      <DayContent core={core} day={screen.day} act={act} openStrength={openStrength} synced={synced} only={selected} />
    </main>
  )
  return (
    <main className="wide">
      <header className="page-head">
        <div className="head-row">
          <div>
            <h1>Hoy</h1>
            <p className="muted">{screen.dateLabel}</p>
          </div>
          <button ref={editButton} className="text head-action" onClick={() => (editing ? volver("/hoy") : ir("/hoy/editar"))}>
            {editing ? core.editTodayDone : core.editTodayEnter}
          </button>
        </div>
        {/* El objetivo vive en un solo sitio, Perfil → Objetivo (decisión 7 de Gabriel, 2026-12-09): esta línea lleva allí */}
        {screen.goalLine && <button className="goal-link" onClick={() => ir("/perfil/objetivo")}>
          {screen.goalLine}<Icon src={chevronRight} size={18} /></button>}
        {screen.noPlan && <p className="goal"><button className="link" onClick={changeGoal}>Quiero un plan de Brivel</button></p>}
      </header>
      <Rescate core={core} act={act} />
      {/* Las carreras preparatorias, con el objetivo, en Perfil → Objetivo (2026-11-23) */}
      <div className="layout">
      <div className="col">
      {screen.goalFinished && (
        <section className="module">
          <h3>Tu carrera ya pasó</h3>
          <p className="muted">¿Qué quieres ahora? Otra carrera, mantener la forma o descansar unos días.</p>
          <button className="primary" onClick={changeGoal}>Elegir objetivo</button>
        </section>
      )}
      {/* «Tu cuerpo hoy» (R3a P1, opción B): el porqué y, si falta el dato de hoy, las tres preguntas aquí mismo */}
      {screen.stateTitle && <section className={`state ${tone}`} aria-label="Tu cuerpo hoy">
        {/* El icono, solo cuando algo cambia el día; con el porqué guardado, una línea y las preguntas */}
        {!screen.why.length && <span className="state-icon"><Icon src={stateIcon} size={22} /></span>}
        <div className="grow">
          <div className="row">
            <p className="state-title grow">{screen.stateTitle}</p>
            {screen.why.length > 0 && <button className="text" aria-expanded={why} onClick={() => setWhy(!why)}>{why ? "Ocultar" : "Por qué"}</button>}
          </div>
          {screen.garminNote && <p className="muted small source">{screen.garminNote}</p>}
          {[...screen.stateDetail, ...(why ? screen.why : [])].map((r, i) => <ReasonRow key={i} core={core} reason={r} tone={tone} />)}
          <CheckIn key={screen.dateLabel} core={core} act={act} screen={screen} />
        </div>
      </section>}
      <Figures figures={screen.figures} />
      {screen.noPlan && screen.day.items.length === 0 && <NoRoutineToday core={core} next={screen.nextRoutine} act={act} openStrength={openStrength} />}
      {screen.rateRun && <RateRun core={core} act={act} run={screen.rateRun} />}
      {items.length === 0
        ? <DayContent core={core} day={screen.day} act={act} openStrength={openStrength} synced={synced} />
        : items.map((item) => (
          <CompactSession key={item.slot} core={core} day={screen.day} item={item} brief={screen.briefs[item.slot]} act={act} openStrength={openStrength} synced={synced}
            wide={wide} selected={wide && item.slot === selected} open={() => (wide ? cambiar : ir)(`/hoy/sesion/${item.slot}`)} />
        ))}
      {/* Lo hecho hoy que no cuenta por ninguna sesión: la misma tarjeta que la planificada, con su detalle */}
      {screen.outside.map((a) => <DoneCard key={a.id ?? a.start} core={core} a={a} compact />)}
      {/* La única invitación a conectar de Hoy, debajo de la sesión para no moverla; cerrada, no vuelve (decisión 7) */}
      {core.connectInvite && (
        <Callout title={core.connectTitle} text={core.connectText} action={core.connectAction} onAction={() => ir(core.connectRoute)}
          onClose={() => act(() => core.closeConnectInvite())} />
      )}
      {/* Widgets (Widgets.tsx), debajo de la sesión */}
      <TodayWidgets core={core} act={act} screen={screen} editing={editing} />
      </div>
      {/* En el ordenador, el detalle de la sesión elegida a la derecha, fijo al desplazar */}
      {wide && selected && (
        <aside className="col side" aria-label="Detalle de la sesión">
          <DayContent core={core} day={screen.day} act={act} openStrength={openStrength} synced={synced} only={selected} />
        </aside>
      )}
      </div>
    </main>
  )
}
