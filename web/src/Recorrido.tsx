// El recorrido de una actividad sin mapa de fondo (AC-3): lo que calcula el núcleo (Track.kt), aquí solo se pinta. Nada sale
// del dispositivo. El cursor (un punto que se lee con el dedo, el ratón o las flechas) lo comparten el recorrido y las gráficas.
import { memo, useLayoutEffect, useMemo, useRef, useState, type ReactNode, type PointerEvent, type KeyboardEvent } from "react"
import { Choice } from "./ProfileParts"
import type { ActivityScreen, Reading, TrackColoring, TrackView, XY } from "./types"

/** Lo último que se eligió (ritmo o pulso), para que la miniatura y la pantalla ampliada no se contradigan. */
let modoGuardado: string | null = null

/** El ancho en píxeles de un elemento, al día cuando cambia (girar el móvil, la letra grande). */
function useAncho(ref: React.RefObject<HTMLElement | null>) {
  const [ancho, setAncho] = useState(0)
  useLayoutEffect(() => {
    const el = ref.current!
    const medir = () => setAncho(el.clientWidth)
    medir()
    const ro = new ResizeObserver(medir)
    ro.observe(el)
    return () => ro.disconnect()
  }, [ref])
  return ancho
}

type Buscar = (e: PointerEvent<HTMLElement>) => number | null

/** Un punto que se elige tocando, arrastrando o con las flechas: un control deslizante para el lector de pantalla y el teclado. */
export function Cursor({ readings, punto, onPunto, nombre, buscar, className, children }:
  { readings: Reading[]; punto: number | null; onPunto: (i: number | null) => void; nombre: string; buscar: Buscar; className?: string; children: ReactNode }) {
  const ultimo = readings.length - 1
  const mover = (i: number) => onPunto(Math.max(0, Math.min(ultimo, i)))
  const tecla = (e: KeyboardEvent) => {
    const i = punto ?? 0
    const paso: Record<string, number> = { ArrowLeft: i - 1, ArrowDown: i - 1, ArrowRight: i + 1, ArrowUp: i + 1, PageDown: i - 10, PageUp: i + 10, Home: 0, End: ultimo }
    if (e.key in paso) { e.preventDefault(); mover(punto == null && (e.key === "ArrowRight" || e.key === "ArrowUp") ? 0 : paso[e.key]) }
    else if (e.key === "Escape" && punto != null) { e.stopPropagation(); onPunto(null) }
  }
  const apuntar = (e: PointerEvent<HTMLElement>) => { const i = buscar(e); if (i != null) onPunto(i) }
  return (
    <div className={className} role="slider" tabIndex={0} aria-label={nombre} aria-valuemin={0} aria-valuemax={ultimo} aria-valuenow={punto ?? 0}
      aria-valuetext={punto == null ? "Ningún punto elegido. Usa las flechas para recorrer la actividad." : readings[punto].label}
      onKeyDown={tecla}
      onPointerDown={(e) => { e.currentTarget.setPointerCapture(e.pointerId); apuntar(e) }}
      onPointerMove={(e) => { if (e.buttons > 0 || e.pointerType === "mouse") apuntar(e) }}>
      {children}
    </div>
  )
}

/** La lectura del punto elegido: tiempo, kilómetro, ritmo, pulso y altitud (los que haya). */
export function Lector({ a, punto }: { a: ActivityScreen; punto: number | null }) {
  const r = punto == null ? null : a.readings[punto]
  const ritmo = a.sport === "cycling" ? "Velocidad" : "Ritmo"
  const campos: [string, string | undefined, boolean][] = [["Tiempo", r?.time, true], ["Kilómetro", r?.km, a.readings.some((x) => x.km)],
    [ritmo, r?.speed, a.readings.some((x) => x.speed)], ["Pulso", r?.hr, a.readings.some((x) => x.hr)], ["Altitud", r?.altitude, a.readings.some((x) => x.altitude)]]
  return (
    <dl className="lector">
      {campos.filter(([, , hay]) => hay).map(([k, v]) => <div key={k}><dt className="muted small">{k}</dt><dd className="mono">{v || "–"}</dd></div>)}
    </dl>
  )
}

const zona = (z: string) => `var(--${z.toLowerCase()})`

/** Los trozos de color, ya en píxeles: solo se rehacen si cambia el tamaño o el color, no al mover el cursor. */
const Trazos = memo(function Trazos({ coloring, box, escala }: { coloring: TrackColoring; box: TrackView["box"]; escala: number }) {
  const d = useMemo(() => coloring.runs.map((r) => ({ z: r.zone, d: "M" + r.points.map((p) => `${((p.x - box.x) * escala).toFixed(1)} ${((p.y - box.y) * escala).toFixed(1)}`).join("L") })), [coloring, box, escala])
  return (
    <>
      {/* El halo del color de la tarjeta separa las zonas claras del fondo (Z1 a Z4 no llegan a 3:1 sobre blanco) */}
      <g className="halo">{d.map((t, i) => <path key={i} d={t.d} />)}</g>
      <g className="trazo">{d.map((t, i) => <path key={i} d={t.d} style={{ stroke: zona(t.z) }} />)}</g>
    </>
  )
})

/** El dibujo: recorrido con color, inicio y fin, marcas de kilómetro, norte y escala. `grande`: el de pantalla completa, con cursor. */
export function Recorrido({ a, modo, punto, onPunto, grande, ampliar }:
  { a: ActivityScreen; modo: string; punto: number | null; onPunto?: (i: number | null) => void; grande?: boolean; ampliar?: () => void }) {
  const ref = useRef<HTMLDivElement>(null)
  const ancho = useAncho(ref)
  const v = a.route!
  const { box } = v
  const escala = ancho / box.w
  const alto = box.h * escala
  const pie = 30  // la franja de debajo: norte y escala no tapan el recorrido
  const px = (p: XY) => [(p.x - box.x) * escala, (p.y - box.y) * escala]
  const coloring = v.colorings.find((c) => c.key === modo) ?? v.colorings[0]
  const lecturas = a.readings.filter((r) => r.at)
  const buscar: Buscar = (e) => {
    const r = e.currentTarget.getBoundingClientRect()
    const [x, y] = [e.clientX - r.left, e.clientY - r.top]
    let mejor: number | null = null, d2 = Infinity
    a.readings.forEach((l, i) => {
      if (!l.at) return
      const [lx, ly] = px(l.at)
      const d = (lx - x) ** 2 + (ly - y) ** 2
      if (d < d2) { d2 = d; mejor = i }
    })
    return mejor
  }
  const marcas = v.marks.length <= 12 ? v.marks : v.marks.filter((m) => m.km % (2 * v.markEvery) === 0)
  const [ix, iy] = px(v.start), [fx, fy] = px(v.end)
  const lectura = punto != null ? a.readings[punto] : null
  const dibujo = (
    <svg width={ancho} height={alto + pie} viewBox={`0 0 ${ancho} ${alto + pie}`} role={grande ? undefined : "img"} aria-label={grande ? undefined : a.trackSummary || "Recorrido"} aria-hidden={grande || undefined}>
      {coloring ? <Trazos coloring={coloring} box={box} escala={escala} /> : (
        <path className="liso" d={"M" + a.track.map((p) => px(p).map((n) => n.toFixed(1)).join(" ")).join("L")} />
      )}
      {marcas.map((m) => { const [x, y] = px(m.at); return (
        <g key={m.km} className="km"><circle cx={x} cy={y} r={3.5} /><text x={x > ancho * 0.8 ? x - 6 : x + 6} y={y - 6} textAnchor={x > ancho * 0.8 ? "end" : "start"}>{m.km}</text></g>) })}
      <circle className="inicio" cx={ix} cy={iy} r={7} />
      <circle className="fin" cx={fx} cy={fy} r={7} />
      {lectura?.at && <circle className="cursor" cx={px(lectura.at)[0]} cy={px(lectura.at)[1]} r={8} />}
      <g className="norte" transform={`translate(${ancho - 40} ${alto + 6})`}>
        <path d="M8 0 L14 16 L8 12 L2 16 Z" /><text x={20} y={15}>N</text>
      </g>
      <g className="escala" transform={`translate(2 ${alto + 8})`}>
        <path d={`M0 0 V12 M0 6 H${(v.scaleLength * escala).toFixed(1)} M${(v.scaleLength * escala).toFixed(1)} 0 V12`} />
        <text x={(v.scaleLength * escala) + 8} y={15}>{v.scaleLabel}</text>
      </g>
    </svg>
  )
  return (
    <div className={`recorrido${grande ? " grande" : ""}`} style={grande ? { maxWidth: `calc((100dvh - 24rem) / ${box.h / box.w})` } : undefined}>
      <div ref={ref} className="lienzo">
        {ancho > 0 && (grande && onPunto && lecturas.length > 0
          ? <Cursor readings={a.readings} punto={punto} onPunto={onPunto} buscar={buscar} nombre={a.trackSummary || "Recorrido"} className="cursor-area">{dibujo}</Cursor>
          : ampliar
            // Tocarlo lo amplía; el teclado y el lector llegan por «Ampliar el recorrido», que está al lado
            ? <button type="button" className="track-toca" tabIndex={-1} aria-label={`Ampliar el recorrido. ${a.trackSummary}`} onClick={ampliar}>{dibujo}</button>
            : dibujo)}
      </div>
      <Leyenda v={v} coloring={coloring} />
    </div>
  )
}

/** Qué significa cada color (con sus valores) y los signos del dibujo: el color nunca es el único canal. */
function Leyenda({ v, coloring }: { v: TrackView; coloring: TrackColoring | undefined }) {
  return (
    <div className="leyenda">
      {coloring && (
        <ul aria-label={`Colores del recorrido por ${coloring.label.toLowerCase()}`}>
          {coloring.legend.map((s) => <li key={s.zone}><span className="muestra" style={{ background: zona(s.zone) }} aria-hidden="true" />{s.text}</li>)}
        </ul>
      )}
      <p className="muted small signos">
        <span><svg width="14" height="14" aria-hidden="true"><circle className="inicio" cx="7" cy="7" r="5" /></svg> Inicio</span>
        <span><svg width="14" height="14" aria-hidden="true"><circle className="fin" cx="7" cy="7" r="5" /></svg> Fin</span>
        {v.markEvery > 0 && <span>Marcas cada {v.markEvery}&nbsp;km</span>}
      </p>
    </div>
  )
}

/** «Ritmo / Pulso»: solo lo que la actividad mide. null si no hay con qué colorear. */
export function ElegirColor({ v, modo, onModo }: { v: TrackView; modo: string; onModo: (m: string) => void }) {
  if (v.colorings.length < 2) return null
  return <Choice label="Color del recorrido" options={v.colorings.map((c): [string, string] => [c.key, c.label])} value={modo} onChange={onModo} />
}

/** El color elegido: lo guardado si la actividad lo tiene, y si no, el primero. */
export function useModo(v: TrackView): [string, (m: string) => void] {
  const [modo, setModo] = useState(() => v.colorings.find((c) => c.key === modoGuardado)?.key ?? v.colorings[0]?.key ?? "")
  return [modo, (m) => { modoGuardado = m; setModo(m) }]
}
