// Calendario mensual, como CalendarScreen.kt: el pasado muestra lo que hiciste y el futuro, el plan; el día elegido, debajo
import { useEffect, useRef, useState, type KeyboardEvent } from "react"
import type { WebApp } from "brivel-shared"
import type { CalendarWeek, DayView, MonthScreen, PlanOverview } from "./types"
import { DayContent, DoneCard, Icon, MoveDialog, SPORT_ICON, type Act } from "./Today"
import { SubScreen } from "./ProfileParts"
import { cambiar, ir, useRuta, volver } from "./ruta"
import check from "../../iosApp/iosApp/Assets.xcassets/check.imageset/check.svg"
import { chevronLeft, chevronRight } from "./icons"

const LETTERS = ["L", "M", "X", "J", "V", "S", "D"]
const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`


/**
 * El plan entero, encima del mes y en una fila; semana a semana, en su pantalla (/calendario/plan). Aquí solo su línea, que el núcleo da sin calcular el plan: el mes ya no paga sus ~150 ms en cada visita y cada cambio (R3a P8 A).
 */
function WholePlan({ subtitle }: { subtitle: string }) {
  return (
    <div className="settings-list">
      <button className="settings-row" onClick={() => ir("/calendario/plan")}>
        <span className="settings-name grow">El plan entero<br /><span className="muted small-text">{subtitle}</span></span>
        <Icon src={chevronRight} size={18} />
      </button>
    </div>
  )
}

/**
 * La semana del día elegido (opción C; Gabriel, 2026-12-30): tocar un día lo abre debajo, y cada sesión que se puede mover
 * lleva «Mover» a la vista.
 */
function Week({ core, act, week, selected, pick }: { core: WebApp; act: Act; week: CalendarWeek; selected: string; pick: (date: string) => void }) {
  const [moving, setMoving] = useState<{ date: string; slot: string } | null>(null)
  return (
    <section className="module week-card" aria-labelledby="semana-titulo">
      <div><h2 id="semana-titulo" className="week-title">{week.title}</h2>{week.totals && <p className="muted small-text">{week.totals}</p>}</div>
      <ul className="agenda">
        {week.days.map((d) => (
          <li key={d.date} className={`agenda-day${d.date === selected ? " selected" : ""}`}>
            <button className="agenda-open" aria-current={d.date === selected ? "date" : undefined} onClick={() => pick(d.date)}>
              <span className={`week-label${d.isToday ? " today" : ""}`} aria-hidden>{d.label}</span><span className="sr-only">{d.spoken}: </span>
              <span className="stack tight grow">
                {d.sessions.length === 0 && <span className="muted">{d.empty}</span>}
                {d.sessions.map((s, i) => (
                  <span key={i} className="week-session"><Icon src={s.done ? check : SPORT_ICON[s.sport] ?? SPORT_ICON.strength} label={s.done ? "Hecha" : undefined} size={16} />
                    <span><strong>{s.title}</strong> <span className="muted small nowrap">{s.detail}</span></span></span>
                ))}
              </span>
            </button>
            {d.sessions.some((s) => s.movable) && (
              <span className="week-moves">
                {d.sessions.filter((s) => s.movable).map((s) => (
                  <button key={s.slot} className="text" aria-haspopup="dialog" aria-label={`Mover ${s.title}, ${d.spoken}`} onClick={() => setMoving({ date: d.date, slot: s.slot! })}>Mover</button>
                ))}
              </span>
            )}
          </li>
        ))}
      </ul>
      {/* Se quita al mover, no al cerrarse la hoja: esa sesión ya no está ese día y volver a pintarla fallaba */}
      {moving && <MoveDialog core={core} act={(...a) => { setMoving(null); return act(...a) }} date={moving.date} slot={moving.slot} close={() => setMoving(null)} />}
    </section>
  )
}

/** El plan entero semana a semana: cada semana hasta la carrera (o lo que queda del bloque) con su fase y su carga. */
function PlanWeeks({ plan }: { plan: PlanOverview }) {
  return (
    <SubScreen title="El plan entero" back={() => volver("/calendario")} backLabel="Volver a Calendario">
      <section className="module">
        <p className="muted small-text">{plan.subtitle}</p>
        {plan.weeks.map((w) => (
          <div key={w.monday} className="row between">
            <span>{w.isCurrent ? <strong>Esta semana</strong> : `Semana del ${w.title}`}{w.phase && <span className="muted small"> · {w.phase}</span>}
              <br /><span className="muted small">{w.race ? `Carrera: ${w.race}` : w.key ?? "Solo fuerza"}</span></span>
            <span className="mono nowrap">{w.time}</span>
          </div>
        ))}
        <p className="muted small">Las semanas que vienen se ajustan a lo que vayas haciendo.</p>
      </section>
    </SubScreen>
  )
}

/** /calendario/plan, el plan semana a semana (decisión del director, 2026-12-05); si no, el mes con el día de la dirección. */
export function Calendar(props: { core: WebApp; act: Act; openStrength: (date: string) => void }) {
  const whole = useRuta() === "/calendario/plan"
  const json = whole ? props.core.planOverviewJson() : null  // el plan entero, solo en su pantalla (R3a P8 A)
  return json ? <PlanWeeks plan={JSON.parse(json) as PlanOverview} /> : <Month {...props} />
}

function Month({ core, act, openStrength }: { core: WebApp; act: Act; openStrength: (date: string) => void }) {
  const subtitle = core.planSubtitle()
  const now = new Date()
  // El día elegido va en la dirección (/calendario/2026-12-03): sigue ahí al recargar
  const selected = /^\/calendario\/(\d{4}-\d{2}-\d{2})$/.exec(useRuta())?.[1] ?? iso(now)
  const setSelected = (date: string) => cambiar(`/calendario/${date}`)
  const [ym, setYm] = useState(() => ({ year: Number(selected.slice(0, 4)), month: Number(selected.slice(5, 7)) }))
  const screen: MonthScreen = JSON.parse(core.monthJson(ym.year, ym.month))
  const day: DayView = JSON.parse(core.dayJson(selected))
  const week: CalendarWeek = JSON.parse(core.calendarWeekJson(selected))
  const move = (delta: number) => {
    const m = ym.month + delta
    setYm(m < 1 ? { year: ym.year - 1, month: 12 } : m > 12 ? { year: ym.year + 1, month: 1 } : { year: ym.year, month: m })
  }
  const cells = screen.weeks.flat()
  const tabStop = cells.some((d) => d.date === selected) ? selected : cells.find((d) => d.inMonth)?.date
  const done = screen.weeks.flat().find((d) => d.date === selected)?.done ?? []
  // Rejilla ARIA: una sola parada del tabulador (el día elegido) y flechas para moverse; Inicio y Fin, la semana
  const grid = useRef<HTMLDivElement>(null)
  const keyMoved = useRef(false)
  useEffect(() => {
    if (!keyMoved.current) return
    keyMoved.current = false
    grid.current?.querySelector<HTMLButtonElement>(`[data-date="${selected}"]`)?.focus()
  }, [selected, ym])
  const onKey = (e: KeyboardEvent) => {
    const [y, m, d] = selected.split("-").map(Number)
    const weekday = (new Date(y, m - 1, d).getDay() + 6) % 7
    const step = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7, Home: -weekday, End: 6 - weekday }[e.key]
    if (step === undefined) return
    e.preventDefault()
    const next = new Date(y, m - 1, d + step)
    keyMoved.current = true
    setSelected(iso(next))
    setYm({ year: next.getFullYear(), month: next.getMonth() + 1 })
  }

  return (
    <main className="wide">
      <div className="layout">
        <div className="col">
          <div className="row month-head">
            <button className="back" aria-label="Mes anterior" onClick={() => move(-1)}><Icon src={chevronLeft} size={24} /></button>
            <h1 className="month-title">{screen.title}</h1>
            <button className="back" aria-label="Mes siguiente" onClick={() => move(1)}><Icon src={chevronRight} size={24} /></button>
          </div>
          {subtitle && <WholePlan subtitle={subtitle} />}
          <div className="month" role="grid" aria-label={screen.title} ref={grid} onKeyDown={onKey}>
            {LETTERS.map((l) => <span key={l} className="muted small month-letter" aria-hidden>{l}</span>)}
            {screen.weeks.map((week) => <div key={week[0].date} role="row" className="month-week">{week.map((d) => {
              const doneSports = [...d.done.map((a) => a.sport), ...d.manual]
              return (
                <button key={d.date} role="gridcell" aria-selected={d.date === selected} data-date={d.date}
                  tabIndex={d.date === tabStop ? 0 : -1}
                  className={`day-cell${d.inMonth ? "" : " out"}${d.isToday ? " today" : ""}${d.date === selected ? " selected" : ""}`}
                  aria-label={`${core.dateLabel(d.date)}${d.planned.length ? `, ${d.planned.length} ${d.planned.length === 1 ? "planificada" : "planificadas"}` : ""}${doneSports.length ? ", hecha" : ""}`}
                  onClick={() => setSelected(d.date)}>
                  <span className="mono">{d.dayOfMonth}</span>
                  <span className="row day-icons">{d.planned.slice(0, 2).map((p, i) => <Icon key={i} src={SPORT_ICON[p.sport] ?? SPORT_ICON.strength} size={14} />)}</span>
                  {doneSports.length > 0 && <span className="row day-done"><Icon src={check} size={14} />{doneSports.length > 1 && doneSports.length}</span>}
                </button>
              )
            })}</div>)}
          </div>
          <p className="row muted small-text legend">
            <Icon src={SPORT_ICON.running} size={16} />planificada <Icon src={check} size={16} />hecha
          </p>
        </div>
        <aside className="col side">
          <Week core={core} act={act} week={week} selected={selected} pick={setSelected} />
          <h2 className="day-title">{core.dateLabel(selected)}</h2>
          {/* Lo hecho que no cuenta por ninguna sesión del plan: la misma tarjeta que la planificada, y se abre */}
          {done.filter((a) => a.outside).map((a, i) => <DoneCard key={a.id ?? i} core={core} a={a} />)}
          <DayContent key={selected} core={core} day={day} act={act} openStrength={openStrength} />
        </aside>
      </div>
    </main>
  )
}
