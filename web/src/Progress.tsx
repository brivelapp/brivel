// Progreso, como ProgressScreen.kt: tu cuerpo frente a tu rango habitual, tu forma, la actividad semanal y lo último hecho
import { useEffect, useRef, useState, type FormEvent } from "react"
import type { WebApp } from "brivel-shared"
import type { Metric, Milestone, Point, ProgressScreen, RecentActivity, WidgetChoice, WidgetView } from "./types"
import { Icon, SPORT_ICON, type Act } from "./Today"
import { ActivityDialog, BadgesCard, Curves } from "./Activities"
import { Choice, Fold, RowButton, SubScreen } from "./ProfileParts"
import { ir, useRuta, volver } from "./ruta"

const BODY = ["sleep", "sleepScore", "deepSleep", "remSleep", "hrv", "restingHR", "spo2", "respiration", "stress", "weight", "bodyFat", "steps"]

/** Línea de evolución con tu rango de fondo (SVG que escala al ancho). */
export function Sparkline({ points, low, high, warn = false }: { points: Point[]; low: number | null; high: number | null; warn?: boolean }) {
  if (points.length < 2) return null
  const values = points.map((p) => p.value)
  const min = Math.min(...values, low ?? Infinity)
  const max = Math.max(...values, high ?? -Infinity)
  const span = max - min || 1
  const y = (v: number) => 60 * (1 - (v - min) / span) + 2
  const path = values.map((v, i) => `${i ? "L" : "M"}${(i / (values.length - 1)) * 100},${y(v)}`).join(" ")
  return (
    <svg className="spark" viewBox="0 0 100 64" preserveAspectRatio="none" aria-hidden="true">
      {low != null && high != null && <rect x="0" y={y(high)} width="100" height={y(low) - y(high)} className="spark-band" />}
      <path d={path} className={warn ? "spark-line warn" : "spark-line"} vectorEffect="non-scaling-stroke" />
    </svg>
  )
}

/** «Tu tendencia» (2026-12-01): cada día en gris, la media de 7 días encima y lo habitual en ti de fondo. */
function TrendChart({ m, core }: { m: Metric; core: WebApp }) {
  const [days, setDays] = useState(30)  // 7, 30 o 90; empieza en 30 (CHART_DAYS en Screens.kt)
  const { normalLow: low, normalHigh: high } = m
  // Los últimos `days` días hasta el último con dato, como lastDays del núcleo
  const lastDate = m.points[m.points.length - 1]?.date ?? ""
  const from = (() => { const d = new Date(`${lastDate}T12:00:00`); d.setDate(d.getDate() - (days - 1)); return d.toISOString().slice(0, 10) })()
  const points = m.points.filter((p) => p.date >= from), trend = m.trend.filter((p) => p.date >= from)
  const periods = (
    <span className="row wrap" role="group" aria-label={`Periodo de ${m.label}`}>
      {[7, 30, 90].map((n) => <button key={n} className="chip" aria-pressed={days === n} onClick={() => setDays(n)}>{n} días</button>)}
    </span>
  )
  if (points.length < 2) return periods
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
      <svg className="trend" viewBox="0 0 100 96" preserveAspectRatio="none" aria-hidden="true">
        {low != null && high != null && <rect x="0" y={y(high)} width="100" height={y(low) - y(high)} rx="1" className="spark-band" />}
        {points.map((p, i) => <ellipse key={p.date} cx={x(i)} cy={y(p.value)} rx={r * 0.7} ry={r * 1.6} className="trend-dot" />)}
        {trend.length > 1 && <polyline points={line} className="trend-line" vectorEffect="non-scaling-stroke" />}
        {last && <ellipse cx={x(index.get(last.date)!)} cy={y(last.value)} rx="1.4" ry="3.2" className="trend-end" vectorEffect="non-scaling-stroke" />}
      </svg>
      <span className="trend-dates"><span>{core.chartDate(points[0].date)}</span><span>{core.chartDate(points[points.length - 1].date)}</span></span>
      <span className="trend-legend">
        {trend.length > 1 && <span><i className="trend-key line" />Tu tendencia</span>}
        <span><i className="trend-key dot" />Cada día</span>
        {low != null && high != null && <span><i className="trend-key" />Tu rango</span>}
      </span>
    </>
  )
}

function MetricRow({ m, core, start = false }: { m: Metric; core: WebApp; start?: boolean }) {
  const [open, setOpen] = useState(start)
  const { normalLow: low, normalHigh: high, latest } = m
  const range = m.rangeText  // escrito en el núcleo (Formats.kt)
  const ranged = low != null && high != null && latest != null && range != null
  let rangeText = "", good = true, mark = 0, band: [number, number] = [0, 0]
  if (ranged) {
    const values = m.points.map((p) => p.value)
    const lo = Math.min(low, ...values), hi = Math.max(high, ...values), pad = (hi - lo) * 0.15
    const f = (v: number) => Math.min(1, Math.max(0, (v - (lo - pad)) / (hi - lo + 2 * pad || 1))) * 100
    const inRange = latest >= low && latest <= high
    // Fuera de rango hacia el lado bueno (más VO2max, menos pulso en reposo) no es un aviso
    good = inRange || (m.higherIsBetter === true && latest > high) || (m.higherIsBetter === false && latest < low)
    rangeText = inRange ? `Dentro de tu rango habitual (${range})` : latest > high ? `Por encima de tu rango habitual (${range})` : `Por debajo de tu rango habitual (${range})`
    mark = f(latest); band = [f(low), f(high)]
  }
  return (
    <>
    <button className="metric" data-metric={m.key} aria-expanded={open} onClick={() => setOpen(!open)}>
      <span className="row between"><span className="metric-label">{m.label}</span>
        <span className="mono metric-value">{m.valueText}</span></span>
      {m.source && <span className="muted small source">{m.source}</span>}
      {ranged && (
        <>
          <span className="range" aria-hidden="true">
            <span className="range-band" style={{ left: `${band[0]}%`, width: `${band[1] - band[0]}%` }} />
            <span className={`range-mark${good ? "" : " warn"}`} style={{ left: `${mark}%` }} />
          </span>
          <span className={`small${good ? " muted" : " caution-text"}`}>{rangeText}</span>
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
  const total = r.zoneMinutes.reduce((a, b) => a + b, 0)
  return (
    <>
    <button className="metric" aria-expanded={open} onClick={() => setOpen(!open)}>
      <span className="row">
        <span className="badge"><Icon src={SPORT_ICON[r.sport] ?? SPORT_ICON.strength} size={18} /></span>
        <span className="grow"><span className="metric-label">{r.title}</span><br />{r.source && <><span className="muted small source">{r.source}</span><br /></>}<span className="muted small">{core.dateLabel(r.date)}</span></span>
        <span className="mono">{r.minutes} min</span>
      </span>
      {open && r.detail && <span className="muted small-text">{r.detail}</span>}
      {open && total > 0 && (
        <>
          <span className="zones-bar">{r.zoneMinutes.map((m, i) => m > 0 && <span key={i} style={{ flex: m, background: `var(--z${Math.min(i + 1, 6)})` }} />)}</span>
          <span className="muted small">{r.zonesText}</span>
        </>
      )}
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
        {tiles.map((t) => (
          <section key={t.key} className="module widget" aria-label={t.title}>
            <h3>{t.title}</h3>
            {t.value == null ? <p className="muted small-text">{t.empty}</p> : (
              <>
                <p><span className="mono widget-value">{t.value}</span>{t.unit && <span className="mono muted">&nbsp;{t.unit}</span>}</p>
                {t.detail && <p className="muted small-text">{t.detail}</p>}
              </>
            )}
          </section>
        ))}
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
  if (page === "medallas" && screen.badges) return (
    <SubScreen title="Medallas" back={() => volver("/progreso")} backLabel="Volver a Progreso"><BadgesCard badges={screen.badges} /></SubScreen>
  )
  if (page === "medidas") return (
    <SubScreen title="Tus medidas" back={() => volver("/progreso")} backLabel="Volver a Progreso"><Measures core={core} act={act} screen={screen} /></SubScreen>
  )
  const body = screen.metrics.filter((m) => BODY.includes(m.key))
  const training = screen.metrics.filter((m) => !BODY.includes(m.key))
  const last = screen.weeklyMinutes.at(-1)?.value ?? 0
  const top = Math.max(...screen.weeklyMinutes.map((p) => p.value), 180)
  const warn = screen.status?.label === "Sobrecarga" || screen.status?.label === "Perdiendo forma"
  return (
    <main className="wide">
      <header className="page-head"><div><p className="muted">Últimos 90 días</p><h1>Progreso</h1></div></header>
      <Tiles core={core} act={act} />
      {!screen.linked && (
        <section className="module">
          <p className="muted">El navegador no puede leer Apple Salud ni Health Connect. Para tener aquí tu sueño, tu variabilidad del pulso o tu pulso en
            reposo, actívalo en la app del móvil y sincroniza.</p>
          <button className="secondary" onClick={openProfile}>Ir a Ajustes</button>
        </section>
      )}
      <div className="stack tight">
        {screen.badges && (
          <RowButton title="Medallas" value={screen.badges.next[0] ? `La más cerca: ${screen.badges.next[0].title}` : screen.badges.nextLevel ?? ""} onClick={() => setPage("medallas")} />
        )}
        {screen.linked && body.length > 0 && (
          <Fold id="cuerpo" open={page === "cuerpo" || undefined} title="Tu cuerpo" line={body.slice(0, 3).map((m) => m.label).join(", ") + (body.length > 3 ? "…" : "")}>
            <section className="module">
              <div className="row between"><h3>Tu cuerpo</h3><span className="muted small">último dato · banda = tu rango</span></div>
              {body.map((m) => <MetricRow key={m.key} m={m} core={core} start={m.key === metric} />)}
            </section>
          </Fold>
        )}
        {screen.linked && (screen.status || training.length > 0) && (
          <Fold id="carga" open={page === "carga" || undefined} title="Carga y frescura" line={screen.status ? screen.status.label : training.map((m) => m.label).slice(0, 3).join(", ")}>
            <section className="module">
              {screen.status && (
                <>
                  <h3>Estado: {screen.status.label.toLowerCase()}</h3>
                  {screen.garminNote && <p className="muted small source">{screen.garminNote}</p>}
                  {(() => { const ctl = screen.metrics.find((m) => m.key === "ctl"); return ctl && <Sparkline points={ctl.points} low={null} high={null} warn={warn} /> })()}
                  <p className="muted">{screen.status.text}</p>
                </>
              )}
              {training.map((m) => <MetricRow key={m.key} m={m} core={core} />)}
            </section>
          </Fold>
        )}
        {screen.linked && (
          <Fold title="Minutos por semana" line={`Esta semana, ${Math.round(last)} de ${screen.weeklyTarget}`}>
            <section className="module">
              <div className="row between"><h3>Actividad semanal</h3><span className="mono">{Math.round(last)} / {screen.weeklyTarget} min</span></div>
              <p className="muted small-text">{screen.weeklyTargetNote}</p>
              <div className="week-bars" role="img" aria-label={`Minutos por semana; esta semana, ${Math.round(last)}`}>
                <span className="target" style={{ bottom: `${(screen.weeklyTarget / top) * 100}%` }} />
                {screen.weeklyMinutes.map((p) => <span key={p.date} className={p.value >= screen.weeklyTarget ? "on" : ""} style={{ height: `${(p.value / top) * 100}%` }} />)}
              </div>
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
        <RowButton title="Tus medidas" value={screen.measures.length ? screen.measures.map((m) => m.label).join(", ") : "Apunta tu peso o tus perímetros"} onClick={() => setPage("medidas")} />
        {screen.strengthRecords.length + screen.milestones.length > 0
          ? <Fold title="Récords y marcas" line={screen.strengthRecords[0]?.title ?? screen.milestones[0]?.title ?? null}><Milestones core={core} screen={screen} /></Fold>
          : <div className="module row-button static"><span className="grow"><strong>Récords y marcas</strong><br /><span className="muted small-text">Saldrán al entrenar</span></span></div>}
      </div>
    </main>
  )
}
