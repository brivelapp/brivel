// Actividades propias (importar un archivo FIT, GPX o TCX y ver su detalle), material con sus kilómetros y medallas: lo que calcula el
// núcleo (Activities.kt, Gear.kt, Badges.kt) y aquí solo se pinta
import { Fragment, useEffect, useRef, useState } from "react"
import type { WebApp } from "brivel-shared"
import { Icon, SPORT_ICON, type Act } from "./Today"
import { Choice } from "./ProfileParts"
import { ir, rutaActividad, volver } from "./ruta"
import { Cursor, ElegirColor, Lector, Recorrido, useModo } from "./Recorrido"
import { chevronLeft } from "./icons"
import type { ActivityRow, ActivityScreen, BadgeView, BadgesScreen, Curve, GearRow, GearScreen, TrackView, XY, ZoneRow } from "./types"
import { preguntar } from "./preguntar"

/** Una línea del núcleo (puntos dentro de un cuadrado de lado 1) como SVG; `height`: alto del dibujo sobre 100 de ancho. */
/** «Tiempo en zonas» como filas con su nombre llano y su cifra: la barra sola no se leía (R7 P7). */
export function Zones({ rows, meanings }: { rows: ZoneRow[]; meanings?: boolean }) {
  if (rows.length === 0) return null
  const top = Math.max(...rows.map((r) => r.minutes))
  return (
    <span className="zones">
      {rows.map((r) => (
        <span key={r.zone} className="zone-row">
          <span className={`zone-name${r.top ? " top" : ""}`}><span>{r.label}</span>{meanings && r.meaning && <><br /><span className="muted small">{r.meaning}</span></>}</span>
          <span className="zone-bar"><span style={{ width: `${(r.minutes / top) * 100}%`, background: `var(--${r.zone.toLowerCase()})` }} /></span>
          <span className="mono small nowrap">{r.text}</span>
        </span>
      ))}
    </span>
  )
}

/** Una línea en tramos: cada tramo es un trozo en marcha, y la pausa queda en blanco (R7 P10). */
function Line({ lines, height, label }: { lines: XY[][]; height: number; label: string }) {
  return (
    <svg viewBox={`0 0 100 ${height}`} preserveAspectRatio="none" role="img" aria-label={label}>
      {lines.map((points, i) => (
        <polyline key={i} points={points.map((p) => `${(p.x * 100).toFixed(2)},${(p.y * height).toFixed(2)}`).join(" ")}
          fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" vectorEffect="non-scaling-stroke" />
      ))}
    </svg>
  )
}

/** El detalle de una actividad, con su propia dirección: cualquier pantalla que enseñe una actividad hecha lleva aquí. */
export function ActivityPage({ core, act, id }: { core: WebApp; act: Act; id: string }) {
  const json = core.activityJson(id)
  if (!json) return (
    <main>
      <div className="row"><button className="back" aria-label="Volver a Actividades" onClick={() => volver("/entrenar/actividades")}><Icon src={chevronLeft} size={24} /></button>
        <h1 className="grow">Actividad no encontrada</h1></div>
      <p className="muted">Esta actividad no está en este dispositivo: puede que la hayas borrado o que se haya importado en otro.</p>
    </main>
  )
  return <Detalle core={core} act={act} id={id} a={JSON.parse(json)} />
}

/** Una gráfica con su cursor: tocarla, arrastrarla o usar las flechas elige un punto que leen todas las gráficas y el recorrido. */
function Grafica({ a, c, punto, onPunto }: { a: ActivityScreen; c: ActivityScreen["charts"][number]; punto: number | null; onPunto: (i: number | null) => void }) {
  const buscar = (e: React.PointerEvent<HTMLElement>) => {
    const r = e.currentTarget.getBoundingClientRect()
    const x = (e.clientX - r.left) / r.width
    let mejor = 0
    a.readings.forEach((l, i) => { if (Math.abs(l.x - x) < Math.abs(a.readings[mejor].x - x)) mejor = i })
    return a.readings.length ? mejor : null
  }
  return (
    <Cursor readings={a.readings} punto={punto} onPunto={onPunto} buscar={buscar} nombre={c.summary} className="cursor-area">
      <Line lines={c.lines} height={24} label={c.summary} />
      {punto != null && <span className="cursor-linea" style={{ left: `${a.readings[punto].x * 100}%` }} />}
    </Cursor>
  )
}

function Detalle({ core, act, id, a }: { core: WebApp; act: Act; id: string; a: ActivityScreen }) {
  const [punto, setPunto] = useState<number | null>(null)
  const [modo, setModo] = useModo(a.route ?? { colorings: [] } as unknown as TrackView)
  const cursor = a.readings.length > 0 && a.charts.some((c) => !c.constant)
  // Orden de la pantalla (decisión C, 2026-12-16): cifras → vueltas o zonas → gráficas → recorrido → mejores marcas
  return (
    <main>
      <div className="row">
        <button className="back" aria-label="Volver" onClick={() => volver("/entrenar/actividades")}><Icon src={chevronLeft} size={24} /></button>
        <div className="grow"><h1>{a.title}</h1><p className="muted small-text">{a.dateLabel} · {a.source}</p></div>
      </div>
      <div className="stats">
        {a.stats.map((s) => <div key={s.label}><span className="muted small">{s.label}</span><br /><span className="mono">{s.value}</span></div>)}
      </div>
      {a.laps.length > 0 && (
        // En el móvil o con letra grande cada vuelta es una tarjeta (CSS); los roles van escritos porque con display distinto de table el navegador los pierde
        <table className="vueltas" role="table" aria-label="Vueltas">
          <thead role="rowgroup"><tr role="row">{["Vuelta", "Tiempo", "Distancia", a.sport === "cycling" ? "Velocidad" : "Ritmo", "Pulso"].map((h) => <th key={h} role="columnheader">{h}</th>)}</tr></thead>
          <tbody role="rowgroup">{a.laps.map((l) => (
            <tr key={l.n} role="row" aria-label={l.label}>
              {[["Vuelta", String(l.n)], ["Tiempo", l.time], ["Distancia", l.distance], [a.sport === "cycling" ? "Velocidad" : "Ritmo", l.pace], ["Pulso", l.hr]].map(([h, v]) =>
                <td key={h} role="cell" data-label={h}>{v}</td>)}
            </tr>
          ))}</tbody>
        </table>
      )}
      {a.zones.length > 0 && <div><h3>{a.zonesTitle}</h3><Zones rows={a.zones} meanings /></div>}
      {cursor && <div><Lector a={a} punto={punto} /><p className="muted small">Pulsa o arrastra una gráfica para leer un punto; con el teclado, usa las flechas.</p></div>}
      {a.charts.map((c) => (
        <div key={c.label} className="chart">
          {/* Una serie constante se dice una sola vez, sin rango; las pausas cortan la línea en vez de inventarla (R7 P10, AC-715) */}
          <div className="row between"><span>{c.label}</span>{!c.constant && <span className="muted small mono">{c.low} – {c.high}</span>}</div>
          {c.constant ? <p className="muted small-text">{c.constant}</p> : cursor ? <Grafica a={a} c={c} punto={punto} onPunto={setPunto} /> : <Line lines={c.lines} height={24} label={c.summary} />}
          {!c.constant && <div className="row between mono muted small"><span>{c.from}</span><span>{c.to}</span></div>}
        </div>
      ))}
      {a.charts.length === 0 && <p className="muted small-text">{a.note ?? "Las gráficas y el recorrido se quedan en el dispositivo que importó o grabó la actividad; aquí está su resumen."}</p>}
      {a.route && (
        <div className="track">
          <div className="row between wrap"><h3>Recorrido</h3>
            <button className="link ampliar" onClick={() => ir(rutaActividad(id) + "/recorrido")}>Ampliar el recorrido</button></div>
          <ElegirColor v={a.route} modo={modo} onModo={setModo} />
          <Recorrido a={a} modo={modo} punto={punto} ampliar={() => ir(rutaActividad(id) + "/recorrido")} />
          <p className="muted small">El recorrido, sin mapa de fondo. Solo está en este dispositivo.</p>
        </div>
      )}
      {a.bests.length > 0 && (
        <div>
          <h3>{a.bestsTitle}</h3>
          {a.bests.map((b) => <div key={b.label} className="row between"><span>{b.label}</span><span className="mono">{b.value}</span></div>)}
        </div>
      )}
      {a.gear && <p className="muted small-text">Material: {a.gear}</p>}
      {/* Sin confirmación: se borra y el aviso, con «Deshacer», dice todo lo que se lleva (decisión D, 2026-12-16) */}
      {a.deletable && <button className="link borrar" onClick={() => act(() => { core.deleteActivity(id); volver("/entrenar/actividades") })}>Borrar la actividad</button>}
    </main>
  )
}

/** El recorrido a pantalla completa, con su dirección (atrás del navegador, «Cerrar» y Esc vuelven al detalle). */
export function RecorridoPage({ core, id }: { core: WebApp; id: string }) {
  const json = core.activityJson(id)
  const a: ActivityScreen | null = json ? JSON.parse(json) : null
  const cerrar = () => volver(rutaActividad(id))
  useEffect(() => {
    const esc = (e: KeyboardEvent) => { if (e.key === "Escape") cerrar() }
    addEventListener("keydown", esc)
    return () => removeEventListener("keydown", esc)
  })
  const [punto, setPunto] = useState<number | null>(null)
  const [modo, setModo] = useModo(a?.route ?? { colorings: [] } as unknown as TrackView)
  return (
    <main className="zoom">
      <div className="row">
        <h1 className="grow">{a?.route ? `Recorrido · ${a.title}` : "Recorrido no encontrado"}</h1>
        <button className="cerrar" onClick={cerrar}>Cerrar</button>
      </div>
      {a?.route ? (
        <>
          <ElegirColor v={a.route} modo={modo} onModo={setModo} />
          <Lector a={a} punto={punto} />
          <Recorrido a={a} modo={modo} punto={punto} onPunto={setPunto} grande />
          <p className="muted small">Pulsa o arrastra sobre el recorrido para leer un punto; con el teclado, enfócalo y usa las flechas. Sin mapa de fondo: no sale nada de este dispositivo.</p>
        </>
      ) : <p className="muted">Esta actividad no tiene recorrido en este dispositivo.</p>}
    </main>
  )
}

/** Entrenar: las actividades propias y el botón de importar un archivo de actividad. */
export function ActivitiesCard({ core, act }: { core: WebApp; act: Act }) {
  const rows: ActivityRow[] = JSON.parse(core.activitiesJson())
  const [all, setAll] = useState(false)
  const file = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState<string | null>(null)  // «Importando 2 de 3…» en el botón mientras importa (R3b C5)
  /** Uno o varios archivos: con uno se abre la actividad; con varios, la lista y el aviso de cuántas (R2 sobre R3b C5). */
  const load = async (list: FileList | null) => {
    const files = [...(list ?? [])]
    if (files.length === 0 || busy) return
    let id: string | null = null
    let ok = 0
    const errors: string[] = []
    for (const [i, f] of files.entries()) {
      const progress = core.importingText(i + 1, files.length)
      setBusy(progress)
      if (files.length > 1) act(() => progress)  // el lector de pantalla oye por cuál va (R9)
      // importFit es síncrono: antes, que se pinte el indicador (el fotograma y lo que sigue a él; crítica de R10w)
      await new Promise((r) => requestAnimationFrame(() => setTimeout(r)))
      try {
        if (f.size > core.maxImportBytes) throw new Error(core.importTooBig)  // antes de abrirlo: agotaría la memoria
        id = core.importFit(new Int8Array(await f.arrayBuffer()))
        ok++
      } catch (e) {
        const why = core.errorText(e, "import")
        errors.push(files.length > 1 ? `${f.name}: ${why}` : why)
      }
    }
    setBusy(null)
    if (file.current) file.current.value = ""
    act(() => {
      if (files.length === 1 && id) ir(rutaActividad(id))
      return [ok > 0 ? core.importedText(ok) : null, ...errors].filter(Boolean).join(". ")
    })
  }
  return (
    <section className="module">
      {/* Por extensión y no por tipo: el sistema da los .fit como «application/octet-stream» (R12, R10a sobre R3b C5) */}
      <input ref={file} type="file" accept=".fit,.gpx,.tcx" multiple hidden aria-label="Archivo de actividad" onChange={(e) => load(e.target.files)} />
      <button className="primary" aria-busy={busy != null} onClick={() => busy == null && file.current?.click()}>{busy ?? "Importar archivos FIT, GPX o TCX"}</button>
      {rows.length === 0 && <p className="muted small-text">Aún no tienes ninguna. Cuentan en tu plan y en Progreso como las del reloj.</p>}
      {(all ? rows : rows.slice(0, 5)).map((r) => (
        <button key={r.id} className="metric" onClick={() => ir(rutaActividad(r.id))}>
          <span className="row">
            <span className="badge"><Icon src={SPORT_ICON[r.sport] ?? SPORT_ICON.strength} size={18} /></span>
            <span className="grow"><span className="metric-label">{r.title}</span><br /><span className="muted small">{core.dateLabel(r.date)}{r.detail && ` · ${r.detail}`}</span></span>
          </span>
        </button>
      ))}
      {!all && rows.length > 5 && <button className="link" onClick={() => setAll(true)}>Ver las {rows.length}</button>}
    </section>
  )
}

const today = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}` }

/** Perfil: zapatillas y bicis con sus kilómetros. */
export function GearCard({ core, act }: { core: WebApp; act: Act }) {
  const screen: GearScreen = JSON.parse(core.gearJson())
  const sports: [string, string][] = JSON.parse(core.gearSportsJson())
  const empty = { id: null as string | null, name: "", sport: sports[0][0], since: today(), startKm: "", limitKm: "" }
  const [form, setForm] = useState<typeof empty | null>(null)
  const edit = (g: GearRow) => setForm({ id: g.id, name: g.name, sport: g.sport, since: g.since,
    startKm: g.startKm ? String(g.startKm).replace(".", ",") : "", limitKm: g.limitKm ? String(g.limitKm).replace(".", ",") : "" })
  const km = (v: string) => v.replace(/[^\d.,]/g, "")
  return (
    <section className="module">
      {!form && <button className="primary" onClick={() => setForm(empty)}>Añadir zapatillas o bici</button>}
      {screen.garminNote && <p className="muted small source">{screen.garminNote}</p>}
      {screen.rows.map((g) => (
        <div key={g.id} className="gear">
          <div className="row between"><span><strong>{g.name}</strong><span className="muted small"> · {g.label}{g.retired ? " · retirado" : g.inUse ? " · en uso" : ""}</span></span>
            <span className="mono nowrap">{g.km}</span></div>
          <span className="muted small">{g.detail}</span>
          {g.warning && <p className="caution-text">{g.warning}</p>}
          {g.uses.length > 0 && screen.rows.some((o) => o.id !== g.id && o.sport === g.sport) && (
            <details><summary className="muted small">Últimas actividades</summary>
              {g.uses.map((u) => (
                <label key={u.activity} className="row between small-text">{u.text}
                  <select aria-label={`Material de la actividad del ${u.text}`} value={g.id} onChange={(e) => act(() => core.moveGearUse(u.activity, e.target.value), "Actividad cambiada de material")}>
                    {screen.rows.filter((o) => o.sport === g.sport).map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
                  </select>
                </label>
              ))}
            </details>
          )}
          <div className="row wrap">
            {!g.inUse && <button className="link" onClick={() => act(() => core.useGear(g.id), `${g.name} está en uso`)}>Poner en uso</button>}
            {!g.retired && <button className="link" onClick={() => act(() => core.retireGear(g.id), `${g.name} está retirado: conserva sus kilómetros`)}>Retirar</button>}
            <button className="link" onClick={() => edit(g)}>Cambiar</button>
            <button className="link" onClick={async () => await preguntar(`¿Borrar «${g.name}»?`, "Borrar", "Se borran también sus kilómetros apuntados.") && act(() => core.deleteGear(g.id), "Material borrado")}>Borrar</button>
          </div>
        </div>
      ))}
      {form ? (
        <>
          <label className="field">Nombre<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
          {form.id == null && (
            <Choice label="Qué es" options={sports} value={form.sport} onChange={(sport) => setForm({ ...form, sport })} />
          )}
          <label className="field">Cuenta las actividades desde<input type="date" value={form.since} max={today()} onChange={(e) => setForm({ ...form, since: e.target.value })} /></label>
          <label className="field">Kilómetros que ya llevaba<input inputMode="decimal" value={form.startKm} onChange={(e) => setForm({ ...form, startKm: km(e.target.value) })} /></label>
          <label className="field">Avisar al pasar de (km, opcional)<input inputMode="decimal" value={form.limitKm} onChange={(e) => setForm({ ...form, limitKm: km(e.target.value) })} /></label>
          <div className="row">
            <button className="primary" onClick={() => act(() => { core.saveGear(form.id, form.name, form.sport, form.since, form.startKm, form.limitKm); setForm(null) }, "Material guardado")}>Guardar</button>
            <button className="secondary" type="button" onClick={() => setForm(null)}>Cancelar</button>
          </div>
        </>
      ) : <p className="muted small-text">{screen.rows.length ? "Brivel suma los km de cada actividad al material en uso de ese deporte." : core.emptyGear}</p>}
    </section>
  )
}

function Badge({ b }: { b: BadgeView }) {
  return (
    <div className="row badge-row">
      <span className={b.earned ? "medal on" : "medal"} aria-hidden="true">{b.points}</span>
      <span className="grow"><strong>{b.title}</strong><span className="muted small"> · {b.group}</span><br />
        <span className="muted small">{b.earned ? `${b.text} Ganada el ${b.earned}.` : b.text}</span>
        {!b.earned && b.progress && (
          <span className="progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(b.fraction * 100)} aria-label={b.progress}>
            <span style={{ width: `${Math.round(b.fraction * 100)}%` }} /></span>
        )}
        {!b.earned && b.progress && <span className="muted small mono">{b.progress}</span>}
      </span>
    </div>
  )
}

/** Progreso: nivel, puntos, medallas ganadas y las siguientes más cercanas. */
export function BadgesCard({ badges }: { badges: BadgesScreen }) {
  const all = [...badges.earned, ...badges.next]
  const [shown, setShown] = useState<string | null>(null)
  const next = badges.next[0]
  return (
    <section className="module" aria-label="Medallas">
      <div className="row">
        <span className="medal on" aria-hidden="true">{badges.level}</span>
        <span className="grow"><strong>Nivel {badges.level} · {badges.points} {badges.points === 1 ? "punto" : "puntos"}</strong>
          {badges.nextLevel && <><br /><span className="muted small">{badges.nextLevel}</span></>}</span>
      </div>
      {badges.garminNote && <p className="muted small source">{badges.garminNote}</p>}
      {next && <><h3>La más cerca</h3><Badge b={next} /></>}
      <h3>{badges.earned.length ? `Tienes ${badges.earned.length} de ${all.length}` : "Todas"}</h3>
      <div className="medal-grid">
        {all.map((b) => (
          <Fragment key={b.id}><button className={`medal-cell${shown === b.id ? " on" : ""}`} aria-pressed={shown === b.id} onClick={() => setShown(shown === b.id ? null : b.id)}>
            <span className={b.earned ? "medal on" : "medal"} aria-hidden="true">{b.points}</span>{b.title}
          </button>
          {/* A todo el ancho, justo debajo de su fila: al final de todas no se veía */}
          {shown === b.id && <div className="medal-detail"><Badge b={b} /></div>}</Fragment>
        ))}
      </div>
    </section>
  )
}

/** Progreso: curvas de potencia y de ritmo de las actividades propias, como tabla. */
export function Curves({ curves }: { curves: Curve[] }) {
  return (
    <>
      {curves.map((c) => (
        <section key={c.title} className="module">
          <h3>{c.title}</h3>
          <p className="muted small-text">Tu mejor media en cada duración, con las actividades que has importado o grabado.</p>
          <table className="laps">
            <thead><tr><th>Duración</th><th>Últimos 90 días</th><th>Tu mejor</th></tr></thead>
            <tbody>{c.rows.map((r) => <tr key={r.duration}><td>{r.duration}</td><td>{r.recent}</td><td>{r.best}</td></tr>)}</tbody>
          </table>
          {c.note && <p className="muted small-text">{c.note}</p>}
        </section>
      ))}
    </>
  )
}
