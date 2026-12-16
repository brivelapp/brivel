// Progreso, como ProgressScreen.kt: tu cuerpo frente a tu rango, tu forma, la actividad semanal y lo último hecho
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import type { ChartView, Metric, Milestone, Point, ProgressScreen, RecentActivity, WeeklyChart, WidgetChoice, WidgetView } from "./types"
import { Icon, SPORT_ICON, type Act } from "./Today"
import { ActivityDialog, BadgesCard, Curves, Zones } from "./Activities"
import { Choice, Fold, RowButton, Split, SubScreen, useAncho } from "./ProfileParts"
import { ir, useRuta, volver } from "./ruta"

const BODY = ["sleep", "sleepScore", "deepSleep", "remSleep", "hrv", "restingHR", "spo2", "respiration", "stress", "weight", "bodyFat", "steps"]

/** Línea de evolución con tu rango de fondo (SVG que escala al ancho). `label`: su nombre para el lector (R7 P3). */
export function Sparkline({ points, low, high, label, warn = false }: { points: Point[]; low: number | null; high: number | null; label: string; warn?: boolean }) {
  if (points.length < 2) return null
  const values = points.map((p) => p.value)
  const min = Math.min(...values, low ?? Infinity)
  const max = Math.max(...values, high ?? -Infinity)
  const span = max - min || 1
  const y = (v: number) => 60 * (1 - (v - min) / span) + 2
  const path = values.map((v, i) => `${i ? "L" : "M"}${(i / (values.length - 1)) * 100},${y(v)}`).join(" ")
  return (
    <svg className="spark" viewBox="0 0 100 64" preserveAspectRatio="none" role="img" aria-label={label}>
      {low != null && high != null && <rect x="0" y={y(high)} width="100" height={y(low) - y(high)} className="spark-band" />}
      <path d={path} className={warn ? "spark-line warn" : "spark-line"} vectorEffect="non-scaling-stroke" />
    </svg>
  )
}

/**
 * «Tu tendencia»: cada día en gris, la media de 7 días encima y tu rango de fondo. La ventana, el resumen para el
 * lector y los pies los da el núcleo (chartView en Charts.kt, R7 P2 y P3): aquí solo se pinta.
 */
function TrendChart({ m, core }: { m: Metric; core: WebApp }) {
  const [days, setDays] = useState(30)  // empieza en 30 en las dos listas (CHART_DAYS y MEASURE_DAYS en el núcleo)
  const { normalLow: low, normalHigh: high } = m
  const periodList: [string, string][] = JSON.parse(core.chartPeriodsJson(m.key))
  const view: ChartView = JSON.parse(core.chartViewJson(JSON.stringify(m), days))
  const points = view.points, trend = view.trend
  const periods = (
    <span className="row wrap" role="group" aria-label={`Periodo de ${m.label}`}>
      {periodList.map(([n, label]) => <button key={n} className="chip" aria-pressed={days === Number(n)} onClick={() => setDays(Number(n))}>{label}</button>)}
    </span>
  )
  // Nadie se queda delante de una gráfica en blanco: se dice por qué y qué hacer (UX-R07-018)
  if (view.empty) return <>{periods}<span className="muted small-text" aria-live="polite">{view.empty}</span></>
  const values = [...points.map((p) => p.value), ...trend.map((p) => p.value)]
  const min = Math.min(...values, low ?? Infinity), max = Math.max(...values, high ?? -Infinity)
  const pad = (max - min) * 0.08 || 1
  const index = new Map(points.map((p, i) => [p.date, i]))
  const x = (i: number) => 2 + (i / (points.length - 1)) * 96  // margen: el punto final no se corta
  const r = points.length <= 10 ? 1.6 : 1  // con 7 días, puntos más grandes
  const y = (v: number) => 94 * (1 - (v - (min - pad)) / (max - min + 2 * pad)) + 1
  const line = trend.map((p) => `${x(index.get(p.date)!).toFixed(2)},${y(p.value).toFixed(2)}`).join(" ")
  const last = trend[trend.length - 1]
  return (
    <>
      {periods}
      {/* El resumen es el nombre de la gráfica y se vuelve a anunciar al cambiar de periodo (R7 P3) */}
      <svg className="trend" viewBox="0 0 100 96" preserveAspectRatio="none" role="img" aria-label={view.summary} aria-live="polite">
        {low != null && high != null && <rect x="0" y={y(high)} width="100" height={y(low) - y(high)} rx="1" className="spark-band" />}
        {points.map((p, i) => <ellipse key={p.date} cx={x(i)} cy={y(p.value)} rx={r * 0.7} ry={r * 1.6} className="trend-dot" />)}
        {trend.length > 1 && <polyline points={line} className="trend-line" vectorEffect="non-scaling-stroke" />}
        {last && <ellipse cx={x(index.get(last.date)!)} cy={y(last.value)} rx="1.4" ry="3.2" className="trend-end" vectorEffect="non-scaling-stroke" />}
      </svg>
      {/* Con la cifra, no solo la fecha: antes no había ni un número en el eje */}
      <span className="trend-dates"><span>{view.fromLabel}</span><span>{view.toLabel}</span></span>
      <span className="trend-legend">
        {trend.length > 1 && <span><i className="trend-key line" />Tu tendencia</span>}
        <span><i className="trend-key dot" />Cada día</span>
        {low != null && high != null && <span><i className="trend-key" />Tu rango</span>}
      </span>
    </>
  )
}

/** Una métrica frente a tu rango. El estado, la frase y el color salen del núcleo (decisión 8 del director). */
function MetricRow({ m, core, start = false }: { m: Metric; core: WebApp; start?: boolean }) {
  const [open, setOpen] = useState(start)
  const { normalLow: low, normalHigh: high, judged } = m
  const ranged = low != null && high != null && judged != null && m.rangeState !== "NONE"
  let mark = 0, band: [number, number] = [0, 0]
  if (ranged) {
    const values = m.points.map((p) => p.value)
    const lo = Math.min(low, ...values), hi = Math.max(high, ...values), pad = (hi - lo) * 0.15
    const f = (v: number) => Math.min(1, Math.max(0, (v - (lo - pad)) / (hi - lo + 2 * pad || 1))) * 100
    mark = f(judged); band = [f(low), f(high)]
  }
  const warn = m.rangeTone === "CAUTION"
  return (
    <>
    <button className="metric" data-metric={m.key} aria-expanded={open} onClick={() => setOpen(!open)}>
      <span className="row between"><span className="metric-label">{m.label}</span>
        <span className="mono metric-value">{m.valueText}</span></span>
      {m.source && <span className="muted small source">{m.source}</span>}
      {/* La cifra grande es la tendencia; el dato del día va debajo, con su fecha si la media se corta (R7 P1) */}
      {m.valueNote && <span className="muted small">{m.valueNote}</span>}
      {ranged && (
        <>
          <span className="range" aria-hidden="true">
            <span className="range-band" style={{ left: `${band[0]}%`, width: `${band[1] - band[0]}%` }} />
            <span className={`range-mark${warn ? " warn" : ""}`} style={{ left: `${mark}%` }} />
          </span>
          <span className={`small${warn ? " caution-text" : " muted"}`}>{m.rangeText}</span>
        </>
      )}
      {m.change && <span className={`small trend-change${m.changeGood === true ? " good" : m.changeGood === false ? " bad" : " muted"}`}>{m.change}</span>}
    </button>
    {/* Fuera del botón: los periodos son botones y no pueden ir dentro de otro */}
    {open && <div className="metric-detail"><TrendChart m={m} core={core} /><span className="muted small-text">{m.explanation}</span></div>}
    </>
  )
}

function Recent({ r, core, act }: { r: RecentActivity; core: WebApp; act: Act }) {
  const [open, setOpen] = useState(false)
  const [detail, setDetail] = useState(false)
  return (
    <>
    <button className="metric" aria-expanded={open} onClick={() => setOpen(!open)}>
      <span className="row">
        <span className="badge"><Icon src={SPORT_ICON[r.sport] ?? SPORT_ICON.strength} size={18} /></span>
        <span className="grow"><span className="metric-label">{r.title}</span><br />{r.source && <><span className="muted small source">{r.source}</span><br /></>}<span className="muted small">{core.dateLabel(r.date)}</span></span>
        <span className="mono">{r.minutes} min</span>
      </span>
      {open && r.detail && <span className="muted small-text">{r.detail}</span>}
      {open && <Zones rows={r.zones} />}
    </button>
    {open && r.own && <button className="link" onClick={() => setDetail(true)}>Ver la actividad</button>}
    {detail && r.own && <ActivityDialog core={core} act={act} id={r.own} onClose={() => setDetail(false)} />}
    </>
  )
}

/** Mejores marcas, semanas seguidas cumpliendo la OMS y récords de fuerza; los umbrales, aparte. */
function Milestones({ core, screen }: { core: WebApp; screen: ProgressScreen }) {
  const row = (m: Milestone) => (
    <div key={m.title} className="row between">
      <span>{m.title}{m.date && <span className="muted small"> · {core.dateLabel(m.date)}</span>}
        {m.source && <span className="muted small source"> · {m.source}</span>}</span>
      <span className="mono nowrap">{m.value}</span>
    </div>
  )
  return (
    <>
      {screen.milestones.length + screen.strengthRecords.length > 0 && (
        <section className="module">
          <h3>Tus hitos</h3>
          {screen.milestones.map(row)}
          {screen.strengthRecords.length > 0 && <p className="muted small-text">Lo más pesado que has levantado en cada ejercicio</p>}
          {screen.strengthRecords.map(row)}
        </section>
      )}
      {screen.thresholds.length > 0 && (
        <section className="module">
          <h3>Tus umbrales</h3>
          <p className="muted small-text">De intervals.icu: con ellos salen tus zonas. Cámbialos allí si haces un test.</p>
          {screen.thresholds.map((t) => (
            <div key={t.label} className="row between"><span>{t.label}<br /><span className="muted small">{t.explanation}</span></span><span className="mono nowrap">{t.value}</span></div>
          ))}
        </section>
      )}
    </>
  )
}

/** Medidas corporales apuntadas a mano (Training.kt): su evolución y el formulario para apuntar la de hoy. */
function Measures({ core, act, screen }: { core: WebApp; act: Act; screen: ProgressScreen }) {
  const kinds: [string, string, string, string][] = JSON.parse(core.measuresJson())
  const [kind, setKind] = useState(kinds[0][0])
  const [value, setValue] = useState("")
  const [error, setError] = useState<string | null>(null)
  const field = useRef<HTMLInputElement>(null)
  const [, , unit, range] = kinds.find(([k]) => k === kind) ?? kinds[0]
  // Intro o «Apuntar»: si no vale, el motivo queda junto al campo (el rango sale del núcleo, igual en las tres apps)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const bad = core.measureError(kind, value) ?? null
    setError(bad)
    if (bad) return field.current?.focus()
    act(() => { core.logMeasure(kind, value); setValue("") }, "Medida apuntada")
  }
  return (
    <section className="module">
      <form className="stack" onSubmit={submit} noValidate>
        <Choice label="Medida" options={kinds.map(([k, label]): [string, string] => [k, label])} value={kind} onChange={(k) => { setKind(k); setError(null) }} />
        <label className="field">Valor ({unit})
          <input ref={field} className="big-input" inputMode="decimal" enterKeyHint="done" value={value}
            aria-invalid={error ? true : undefined} aria-describedby={error ? "medida-error medida-rango" : "medida-rango"}
            onChange={(e) => { setValue(e.target.value.replace(/[^\d.,]/g, "")); setError(null) }} />
        </label>
        <p id="medida-rango" className="muted small-text">Válido: {range}</p>
        {error && <p id="medida-error" className="caution-text">{error}</p>}
        <button className="primary" type="submit">Apuntar</button>
      </form>
      {screen.measures.length > 0 && <h3>Últimas</h3>}
      {screen.measures.map((m) => <MetricRow key={m.key} m={m} core={core} />)}
    </section>
  )
}

/** Los cuatro de arriba, que elige cada uno (decidido el 2026-11-23); «Editar» abre la lista para elegir otros cuatro. */
function Tiles({ core, act }: { core: WebApp; act: Act }) {
  const tiles: WidgetView[] = JSON.parse(core.progressTilesJson())
  const [editing, setEditing] = useState<string[] | null>(null)
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => { if (editing) ref.current?.showModal() }, [editing != null])
  const choices: WidgetChoice[] = JSON.parse(core.tileChoicesJson())
  const toggle = (k: string) => setEditing((e) => e!.includes(k) ? e!.filter((x) => x !== k) : e!.length < 4 ? [...e!, k] : e)
  return (
    <>
      <div className="row"><span className="grow" /><button className="text" onClick={() => setEditing(tiles.map((t) => t.key))}>Editar</button></div>
      <div className="widgets">
        {tiles.map((t) => {
          const inside = (
            <>
              <h3>{t.title}</h3>
              {t.value == null ? <p className="muted small-text">{t.empty}</p> : (
                <>
                  <p><span className="mono widget-value">{t.value}</span>{t.unit && <span className="mono muted">&nbsp;{t.unit}</span>}</p>
                  {t.detail && <p className="muted small-text">{t.detail}</p>}
                </>
              )}
            </>
          )
          // La tesela abre su métrica, con «Tu cuerpo» y la fila ya desplegadas: la VFC a 90 días baja de 4 toques a 2
          // (R3c P5, UX-R03c-004). El destino lo da el núcleo (widgetTarget en Widgets.kt)
          return t.target
            ? <button key={t.key} className="module widget tile-link" onClick={() => ir(t.target!)}>{inside}</button>
            : <section key={t.key} className="module widget" aria-label={t.title}>{inside}</section>
        })}
      </div>
      {editing && (
        <dialog className="sheet" ref={ref} onClose={() => setEditing(null)} aria-label="Elige 4">
          <div className="row"><h2 className="grow">Elige 4</h2>
            <button className="text" disabled={editing.length !== 4}
              onClick={() => { act(() => core.setProgressTiles(JSON.stringify(editing))); setEditing(null) }}>Listo</button></div>
          <p className="muted small-text">Los cuatro de arriba en Progreso. Lo que no elijas sigue debajo. {editing.length} de 4.</p>
          <div className="chips" role="group" aria-label="Datos de arriba">
            {choices.map((c) => <button key={c.key} className="chip" aria-pressed={editing.includes(c.key)} onClick={() => toggle(c.key)}>{c.title}</button>)}
          </div>
        </dialog>
      )}
    </>
  )
}

export function Progress({ core, act, openProfile }: { core: WebApp; act: Act; openProfile: () => void }) {
  const screen: ProgressScreen = JSON.parse(core.progressJson())
  const ruta = useRuta()
  // Las que tienen su pantalla (2026-11-23): /progreso/medallas y /progreso/medidas. Desde los widgets de Hoy (R3a P2),
  // /progreso/cuerpo/<métrica> y /progreso/carga abren su pliegue (y la métrica) y bajan hasta él; el atrás vuelve a Hoy
  const [, , page, metric] = ruta.split("/")
  const setPage = (p: string) => ir(`/progreso/${p}`)
  useEffect(() => {
    if (page !== "cuerpo" && page !== "carga") return
    const el = document.querySelector<HTMLElement>(metric ? `[data-metric="${metric}"]` : `[data-fold="${page}"] summary`)
    el?.scrollIntoView({ block: "start" })
    el?.focus({ preventScroll: true })  // después del título que pone llegar(): el lector sigue desde lo que se abrió
  }, [ruta])
  const wide = useAncho()
  const open: [string, ReactNode] | undefined = page === "medallas" && screen.badges ? ["Medallas", <BadgesCard badges={screen.badges} />]
    : page === "medidas" ? ["Tus medidas", <Measures core={core} act={act} screen={screen} />] : undefined
  if (open && !wide) return <SubScreen title={open[0]} back={() => volver("/progreso")} backLabel="Volver a Progreso">{open[1]}</SubScreen>
  const body = screen.metrics.filter((m) => BODY.includes(m.key))
  const training = screen.metrics.filter((m) => !BODY.includes(m.key))
  const weekly: WeeklyChart | null = screen.weeklyChart
  const last = weekly?.bars.at(-1)?.minutes ?? 0
  // El color sale del tono del núcleo y no de comparar la etiqueta, que se rompía en cada renombrado (R8 P5)
  const warn = screen.status?.tone === "CAUTION"
  // En el ordenador los 4 widgets van en una fila y la lista, con su detalle a la derecha (T8.2)
  const top = <>
      <header className="page-head"><div><h1>Progreso</h1><p className="muted">Últimos 90 días</p></div></header>
      <Tiles core={core} act={act} />
      {!screen.linked && (
        <section className="module">
          <p className="muted">{core.emptyWebHealth}</p>
          <button className="secondary" onClick={openProfile}>Ir a Ajustes</button>
        </section>
      )}
  </>
  const list = <div className="stack tight">
        {screen.badges && (
          <RowButton title="Medallas" value={screen.badges.next[0] ? `La más cerca: ${screen.badges.next[0].title}` : screen.badges.nextLevel ?? ""} current={page === "medallas"} onClick={() => setPage("medallas")} />
        )}
        {screen.linked && body.length > 0 && (
          <Fold id="cuerpo" open={page === "cuerpo" || undefined} title="Tu cuerpo" line={body.slice(0, 3).map((m) => m.label).join(", ") + (body.length > 3 ? "…" : "")}>
            <section className="module">
              <div className="row between"><h3>Tu cuerpo</h3><span className="muted small">tu tendencia · la banda es tu rango</span></div>
              {body.map((m) => <MetricRow key={m.key} m={m} core={core} start={m.key === metric} />)}
            </section>
          </Fold>
        )}
        {screen.linked && (screen.status || training.length > 0) && (
          <Fold id="carga" open={page === "carga" || undefined} title="Carga y frescura" line={screen.status ? screen.status.label : training.map((m) => m.label).slice(0, 3).join(", ")}>
            <section className="module">
              {screen.status && (
                <>
                  <h3 className={warn ? "caution-text" : undefined}>Estado: {screen.status.label.toLowerCase()}</h3>
                  {screen.garminNote && <p className="muted small source">{screen.garminNote}</p>}
                  <p className="muted">{screen.status.text}</p>
                </>
              )}
              {/* Las tres cifras en llano, sin la línea que hacía de 1,5 puntos un sismógrafo (R7 P4) */}
              {screen.load.length > 0 && (
                <>
                  <div className="load-rows">
                    {screen.load.map((l) => (
                      <div key={l.label}><span className="muted small">{l.label}</span><br />
                        <span className="mono widget-value">{l.value}</span><br /><span className="muted small">{l.detail}</span></div>
                    ))}
                  </div>
                  <p className="muted small-text">{screen.loadNote}</p>
                </>
              )}
              {training.map((m) => <MetricRow key={m.key} m={m} core={core} />)}
            </section>
          </Fold>
        )}
        {screen.linked && weekly && (
          <Fold title="Minutos por semana" line={`Esta semana, ${last} de ${screen.weeklyTarget}`}>
            <section className="module">
              <div className="row between"><h3>Actividad semanal</h3><span className="mono">{last} / {screen.weeklyTarget} min</span></div>
              {/* La frase ya contesta; la gráfica es el detalle (R7 P5) */}
              <p>{weekly.summary}</p>
              <p className="muted small-text">{screen.weeklyTargetNote}</p>
              <div className="week-bars" role="img" aria-label={weekly.summary}>
                <span className="target" style={{ bottom: `${(weekly.target / weekly.top) * 100}%` }}><span className="mono">{weekly.target}</span></span>
                {weekly.bars.map((b) => (
                  <span key={b.date} className={`week-bar ${b.state.toLowerCase()}`} style={{ height: `${(b.minutes / weekly.top) * 100}%` }} />
                ))}
              </div>
              <span className="trend-dates">{weekly.labels.map((l, i) => <span key={i}>{l}</span>)}</span>
              <span className="trend-legend">
                <span><i className="week-key done" />Cumplida</span>
                <span><i className="week-key under" />Por debajo</span>
                <span><i className="week-key current" />En curso</span>
              </span>
            </section>
          </Fold>
        )}
        {screen.predictions.length > 0 && (
          <Fold title="Predicciones de carrera" line={screen.predictions.slice(0, 2).map((p) => `${p.distance} ${p.time}`).join(" · ")}>
            <section className="module">
              <h3>Tiempos previstos</h3>
              {screen.garminNote && <p className="muted small source">{screen.garminNote}</p>}
              {screen.predictions.map((p) => <p key={p.distance} className="row between"><span>{p.distance}</span><span className="mono">{p.time}</span></p>)}
              {screen.predictionSource && <p className="muted small-text">Calculado con {screen.predictionSource} (fórmula de Daniels).</p>}
            </section>
          </Fold>
        )}
        {screen.recent.length > 0 && (
          <Fold title="Actividades recientes" line={screen.recent[0].title}>
            <section className="module">
              <h3>Tus últimos entrenamientos</h3>
              {screen.recent.map((r, i) => <Recent key={i} r={r} core={core} act={act} />)}
            </section>
          </Fold>
        )}
        {screen.curves.length > 0 && (
          <Fold title="Curvas de ritmo y potencia" line={screen.curves.map((c) => c.title).join(" · ")}>
            <Curves curves={screen.curves} />
          </Fold>
        )}
        <RowButton title="Tus medidas" value={screen.measures.length ? screen.measures.map((m) => m.label).join(", ") : "Apunta tu peso o tus perímetros"} current={page === "medidas"} onClick={() => setPage("medidas")} />
        {screen.strengthRecords.length + screen.milestones.length > 0
          ? <Fold title="Récords y marcas" line={screen.strengthRecords[0]?.title ?? screen.milestones[0]?.title ?? null}><Milestones core={core} screen={screen} /></Fold>
          : <div className="module row-button static"><span className="grow"><strong>Récords y marcas</strong><br /><span className="muted small-text">{core.emptyRecords}</span></span></div>}
      </div>
  return wide ? <Split className="progreso" top={top} list={list} title={open?.[0]}>{open?.[1]}</Split> : <main className="wide">{top}{list}</main>
}
