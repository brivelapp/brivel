// Entrenar (docs/VISION.md §5; por secciones desde el 2026-11-23): arriba, las dos píldoras de lo que se hace ya
// (la fuerza de hoy o «Entrenar sin rutina», del núcleo, y, en la web, que no graba con GPS, «Importar actividad»); debajo,
// lo tuyo plegado en una línea.
import type { ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import type { Act } from "./Today"
import type { FreeWorkout, Routine } from "./types"
import { RoutinesCard } from "./Routines"
import { LibraryCard } from "./Library"
import { SessionsCard } from "./Sessions"
import { ActivitiesCard } from "./Activities"
import { RowButton, Split, SubScreen, useAncho } from "./ProfileParts"
import { ir, useRuta, volver } from "./ruta"
import { preguntar } from "./preguntar"

const count = (n: number, one: string, many: string) => n === 0 ? "Ninguna todavía" : n === 1 ? `1 ${one}` : `${n} ${many}`

export function Train({ core, act, openStrength }: { core: WebApp; act: Act; openStrength: (date: string) => void }) {
  const json = core.workoutTodayJson()
  const workout: FreeWorkout | null = json ? JSON.parse(json) : null
  const action = core.trainStrengthAction
  const note = core.noRoutineNote
  const routines: Routine[] = JSON.parse(core.routinesJson())
  const sessions: unknown[] = JSON.parse(core.ownSessionsJson())
  const activityCount = (JSON.parse(core.activitiesJson()) as unknown[]).length
  const custom: unknown[] = JSON.parse(core.customExercisesJson())
  const start = (routineId: string | null) => act(() => openStrength(core.startWorkout(routineId)))
  const page = useRuta().split("/")[2]  // cada parte, su pantalla: /entrenar/sesiones, rutinas, actividades o biblioteca
  const setPage = (p: string) => ir(`/entrenar/${p}`)
  const back = () => volver("/entrenar")
  const detail: Record<string, [string, ReactNode]> = {
    sesiones: ["Sesiones", <SessionsCard core={core} act={act} />],
    rutinas: ["Rutinas de fuerza", <>
      {!workout && routines.length > 0 && (
        <div className="row wrap">{routines.map((r) => <button key={r.id} className="secondary" onClick={() => start(r.id)}>Empezar «{r.name}»</button>)}</div>
      )}
      <RoutinesCard core={core} act={act} />
    </>],
    actividades: ["Actividades", <ActivitiesCard core={core} act={act} />],
    biblioteca: ["Biblioteca de ejercicios", <LibraryCard core={core} act={act} />],
  }
  const wide = useAncho()
  const open = detail[page]
  if (open && !wide) return <SubScreen title={open[0]} back={back} backLabel="Volver a Entrenar">{open[1]}</SubScreen>
  const list = <>
      <header className="page-head"><div><h1>Entrenar</h1><p className="muted">Por tu cuenta</p></div></header>
      <div className="row pills">
        <button className="primary grow" onClick={() => act(() => openStrength(core.openTrainStrength()))}>{action}</button>
        <button className="secondary grow" onClick={() => setPage("actividades")}>Importar actividad</button>
      </div>
      {/* Los días con fuerza del plan o de una rutina, la píldora abre esa; sin rutina, debajo (R3b C1, decisión 3) */}
      {(action === core.todayStrengthStart || note) && (
        <div className="stack tight">
          {action === core.todayStrengthStart && <button className="text" onClick={() => start(null)}>{core.noRoutineAction}</button>}
          {note && <p className="muted">{note}</p>}
        </div>
      )}
      {workout && (
        <section className="module">
          <p>Hoy: <strong>{workout.name}</strong><span className="muted"> · {workout.exercises.length === 1 ? "1 ejercicio" : `${workout.exercises.length} ejercicios`}</span></p>
          <button className="link" onClick={async () => await preguntar("¿Descartar el entreno de hoy?", "Descartar", "Se borran también las series que has apuntado en él.")
            && act(() => core.discardWorkout(), "Entreno descartado: hoy vuelve a tu plan")}>Descartar el entreno</button>
        </section>
      )}
      <h2 className="settings-title">Lo tuyo</h2>
      <div className="stack tight">
        <RowButton title="Sesiones" value={count(sessions.length, "sesión", "sesiones") + " · carrera, bici, natación"} current={page === "sesiones"} onClick={() => setPage("sesiones")} />
        <RowButton title="Rutinas de fuerza" value={count(routines.length, "rutina", "rutinas") + (custom.length ? ` · ${custom.length} ejercicios propios` : " · sustituyen a la del plan")} current={page === "rutinas"} onClick={() => setPage("rutinas")} />
        <RowButton title="Actividades" value={count(activityCount, "actividad", "actividades") + " · importar FIT, GPX o TCX"} current={page === "actividades"} onClick={() => setPage("actividades")} />
      </div>
      <h2 className="settings-title">Consultar</h2>
      <RowButton title="Biblioteca de ejercicios" value="Busca por zona del cuerpo o material" current={page === "biblioteca"} onClick={() => setPage("biblioteca")} />
  </>
  return wide ? <Split list={list} title={open?.[0]}>{open?.[1]}</Split> : <main className="wide">{list}</main>
}
