// Los dibujos de los ejercicios, como Figure.kt de Android: el núcleo decide las marcas (FigureG.kt) y aquí se pintan
import { useMemo } from "react"
import type { WebApp } from "brivel-shared"
import arrow from "../../iosApp/iosApp/Assets.xcassets/arrow_right.imageset/arrow_right.svg"
import { Icon } from "./Today"
import type { FigureView, Mark } from "./types"

const useFigure = (core: WebApp, name: string): FigureView | null =>
  useMemo(() => { const json = core.exerciseFigureJson(name); return json ? JSON.parse(json) : null }, [core, name])

/** Las marcas sobre su rejilla: 48 × 48 el muñeco, 40 × 80 el mapa. */
function Marks({ marks, width, grid = [48, 48] }: { marks: Mark[]; width: number; grid?: [number, number] }) {
  return (
    <svg className="figure" width={width} height={width * grid[1] / grid[0]} viewBox={`0 0 ${grid[0]} ${grid[1]}`} aria-hidden="true">
      {marks.map((m, i) => {
        const color = `var(--fig-${m.role})`
        return !m.d ? <circle key={i} cx={m.x} cy={m.y} r={m.r} fill={color} />
          : m.fill ? <path key={i} d={`${m.d}z`} fill={color} />
          : <path key={i} d={m.d} fill="none" stroke={color} strokeWidth={m.w} />
      })}
    </svg>
  )
}

/** El icono de un ejercicio en su caja: la postura final. `small`, en una lista. */
export function Figure({ core, name, small }: { core: WebApp; name: string; small?: boolean }) {
  const f = useFigure(core, name)
  return f && <span className={small ? "figure-box small-figure" : "figure-box"}><Marks marks={f.end} width={small ? 40 : 56} /></span>
}

/** La figura entera: inicio → final y el mapa de lo que trabaja, delante y detrás. */
export function FigureFull({ core, name }: { core: WebApp; name: string }) {
  const f = useFigure(core, name)
  return f && (
    <div className="figure-full">
      <span className="figure-pose"><Marks marks={f.start} width={80} />{f.startLabel}</span>
      <Icon src={arrow} size={20} />
      <span className="figure-pose"><Marks marks={f.end} width={80} />{f.endLabel}</span>
      <Marks marks={f.front} width={26} grid={[40, 80]} />
      <Marks marks={f.back} width={26} grid={[40, 80]} />
    </div>
  )
}
