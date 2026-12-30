// Raíz de la web: portada, bienvenida e inicio de sesión para quien no tiene datos aquí; después, Hoy y Perfil
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react"
import { WebApp } from "brivel-shared"
import { Footer, Icon, Today, type Act } from "./Today"
import { Landing, Pulse } from "./Landing"
import { Onboarding } from "./Onboarding"
import { Profile } from "./Profile"
import { Rescate } from "./ProfileParts"
import { Calendar } from "./Calendar"
import { Progress } from "./Progress"
import { Strength } from "./Strength"
import { Train } from "./Train"
import { RoutineEditor } from "./Routines"
import { ActivityPage, RecorridoPage } from "./Activities"
import { SyncCard, errorText, rejoinAction } from "./Sync"
import { loadKeys } from "./sync"
import { pullGarmin } from "./garmin"
import { cambiar, existe, ir, llegar, useRuta, volver, vueltaGarmin, vueltaIntervals } from "./ruta"
import { Notice, refocus, successors, type NoticeData } from "./Notice"
import { chevronLeft } from "./icons"

// Cada sección, con su dirección (src/ruta.ts)
const TABS: [string, string][] = [["hoy", "Hoy"], ["calendario", "Calendario"], ["entrenar", "Entrenar"], ["progreso", "Progreso"], ["perfil", "Perfil"]]

export function App({ core }: { core: WebApp }) {
  const [, setVersion] = useState(0)
  const [notice, setNotice] = useState<NoticeData | null>(null)
  const setMessage = (text: string | null, action?: NoticeData["action"]) => setNotice(text ? { text, action } : null)
  const closeNotice = useCallback(() => setNotice(null), [])
  const ruta = useRuta()
  useLayoutEffect(llegar, [ruta])  // arriba o donde se dejó, el foco y el título de la pestaña
  // Si lo pulsado desaparece al hacer la acción, el foco pasa a lo siguiente (después de los hijos, que pueden llevarlo a otro sitio)
  const focusAfter = useRef<Element[] | null>(null)
  useEffect(() => { refocus(focusAfter.current); focusAfter.current = null })
  const entrada = ruta === "/" || ruta === "/bienvenida" || ruta === "/iniciar-sesion"
  const tab = entrada ? "hoy" : ruta.split("/")[1]
  // Con datos, la portada y la entrada llevan a Hoy; sin ellos, lo de dentro lleva a la portada (R2 §5.1)
  const canonical = core.needsOnboarding ? (core.hasProfile || entrada || !existe(ruta) ? null : "/") : entrada ? "/hoy" : null
  useEffect(() => { if (canonical) cambiar(canonical) }, [canonical])
  // Con la pantalla quieta, el Calendario de hoy queda calculado: abrirlo ya no espera al núcleo (m-calendario)
  useEffect(() => { const t = window.setTimeout(() => core.warmCalendar(), 400); return () => window.clearTimeout(t) }, [core])
  // Sesión de fuerza abierta, a pantalla completa
  const strengthDate = existe(ruta) ? /^\/entrenar\/fuerza\/(.+)$/.exec(ruta)?.[1] ?? null : null
  const openStrength = useCallback((date: string) => ir(`/entrenar/fuerza/${date}`), [])
  const closeStrength = useCallback(() => { core.closeStrength(); volver("/entrenar") }, [core])
  // El editor de rutina, a pantalla completa con su dirección (decisión 6 del director)
  const routineId = existe(ruta) ? /^\/entrenar\/rutinas\/(.+)$/.exec(ruta)?.[1] ?? null : null
  // El detalle de una actividad hecha, a pantalla completa con su dirección (la misma desde Calendario, Hoy, Progreso y Entrenar)
  const activityRoute = existe(ruta) ? /^\/entrenar\/actividades\/([^/]+)$/.exec(ruta) : null
  // Al cerrar la sesión, el foco vuelve al botón que la abrió (para quien usa el teclado o un lector de pantalla)
  const lastStrength = useRef<string | null>(null)
  useEffect(() => {
    if (strengthDate) lastStrength.current = strengthDate
    else if (lastStrength.current) document.querySelector<HTMLElement>(`[data-strength="${lastStrength.current}"]`)?.focus()
  }, [strengthDate])
  const refresh = () => setVersion((v) => v + 1)
  useEffect(() => {  // lo que guarda otra pestaña (main.tsx ya lo ha leído): se pinta
    const otra = (e: StorageEvent) => { if (e.key === "brivel.data" || e.key === null) refresh() }
    addEventListener("storage", otra)
    return () => removeEventListener("storage", otra)
  }, [])

  // Con la sincronización activada, cada cambio se sube poco después (varios seguidos, de una vez)
  const syncTimer = useRef<number | undefined>(undefined)
  const syncSoon = () => {
    core.retireFromWatch().catch(() => {})  // sin red, se reintenta en el próximo cambio o al abrir
    if (!core.syncActive) return
    clearTimeout(syncTimer.current)
    syncTimer.current = window.setTimeout(() => core.syncNow().then(
      (conflict) => { if (conflict) setMessage(conflict); refresh() },
      (e) => setMessage(errorText(core, e), rejoinAction(core, e)),
    ), 1500)
  }
  useEffect(() => {
    loadKeys().then((keys) => {
      if (!keys) return
      core.useSync(keys)
      refresh()
      syncSoon()
    })
    // Lo que Garmin dejó en el buzón: al abrir y cada vez que se vuelve a la pestaña; sin conexión no hace nada
    const pull = () => {
      pullGarmin(core).then((n) => { if (n) { refresh(); syncSoon() } }, () => {})
      core.retireFromWatch().catch(() => {})
      if (core.intervalsAthlete) core.syncIntervals().then(refresh, () => {})
    }
    const back = vueltaIntervals()
    if (back) {
      core.finishIntervals(back).then(() => { setMessage("intervals.icu conectado"); refresh(); syncSoon() },
        (e) => setMessage(core.errorText(e, "intervals")))
    } else if (!vueltaGarmin) pull()
    const onVisible = () => { if (document.visibilityState === "visible") pull() }
    document.addEventListener("visibilitychange", onVisible)
    return () => document.removeEventListener("visibilitychange", onVisible)
  }, [core])
  // Lo que se puede deshacer lo dice el núcleo: si tras la acción hay undoText, el aviso lleva «Deshacer» (UX T2)
  const run = (f: () => void | string, success: string | undefined, back: Element[]) => {
    focusAfter.current = back
    try {
      const said = f()
      const undo = core.undoText
      setMessage(undo ?? (typeof said === "string" ? said : success ?? null),
        undo ? { label: "Deshacer", run: () => run(() => core.undo(), undefined, back) } : undefined)
      syncSoon()
    } catch (e) {
      setMessage(core.errorText(e, null))
    }
    refresh()
  }
  const act: Act = (f, success) => {
    core.forgetUndo()
    run(f, success, successors(document.activeElement))
  }
  const synced = (m: string | null, action?: NoticeData["action"]) => {
    setMessage(m, action)
    refresh()
  }
  const status = <Notice notice={notice} close={closeNotice} />

  if (core.needsOnboarding) {
    // Con perfil (cambiar de objetivo) va directo a la pregunta del objetivo
    if (core.hasProfile || ruta === "/bienvenida") {
      return (
        <>
          <Onboarding core={core} onExit={core.hasProfile ? undefined : () => volver("/")}
            onDone={(error) => { if (error) setMessage(error); else { ir("/hoy", true); syncSoon() } refresh() }} />
          {status}
        </>
      )
    }
    if (ruta === "/iniciar-sesion") {
      return (
        <main className="question">
          <button className="back" aria-label="Atrás" onClick={() => volver("/")}><Icon src={chevronLeft} size={24} /></button>
          <h1 className="question-title">Iniciar sesión</h1>
          <p className="muted">Brivel no tiene cuentas con contraseña: en el móvil, abre Perfil → Ajustes → «Usar en otros dispositivos» → «Ver código» y escríbelo aquí.</p>
          <SyncCard core={core} onDone={synced} joinOnly />
          {status}
        </main>
      )
    }
    if (!existe(ruta)) return <NotFound home="/" />
    return (
      <>
        <Rescate core={core} act={act} />
        <Landing onStart={() => ir("/bienvenida")} onLogin={() => ir("/iniciar-sesion")} />
        <Footer />
      </>
    )
  }

  // «Cambiar objetivo», «Quiero un plan de Brivel» y «Elegir objetivo»: la pregunta encima, sin borrar el objetivo hasta
  // guardar otro; «Atrás» y el atrás del navegador vuelven sin cambiar nada (R3c P1, como Onboarding.kt)
  if (ruta === "/perfil/objetivo/cambiar") {
    return (
      <>
        <Onboarding core={core} onExit={() => volver("/perfil/objetivo")}
          onDone={(error) => { if (error) setMessage(error); else { volver("/perfil/objetivo"); syncSoon() } refresh() }} />
        {status}
      </>
    )
  }

  if (routineId) {
    return (
      <>
        <RoutineEditor key={routineId} core={core} act={act} id={routineId === "nueva" ? "" : routineId} />
        {status}
      </>
    )
  }

  const zoomRoute = existe(ruta) ? /^\/entrenar\/actividades\/([^/]+)\/recorrido$/.exec(ruta) : null
  if (zoomRoute && !core.needsOnboarding) {
    return (
      <>
        <RecorridoPage core={core} id={decodeURIComponent(zoomRoute[1])} />
        {status}
      </>
    )
  }
  if (activityRoute && !core.needsOnboarding) {
    return (
      <>
        <ActivityPage core={core} act={act} id={decodeURIComponent(activityRoute[1])} />
        {status}
      </>
    )
  }

  if (strengthDate) {
    return (
      <>
        <Strength core={core} date={strengthDate} act={act} close={closeStrength} />
        {status}
      </>
    )
  }

  return (
    <>
      <nav className="topbar" aria-label="Secciones">
        <span className="brand"><span className="brand-mark"><Pulse size={20} /></span>brivel</span>
        <div className="tabs">
          {TABS.map(([t, label]) => (
            <button key={t} className="tab" aria-current={tab === t ? "page" : undefined} onClick={() => ir(`/${t}`)}>{label}</button>
          ))}
        </div>
      </nav>
      {!existe(ruta) ? <NotFound home="/hoy" /> : <>
        {tab === "hoy" && <Today core={core} act={act} synced={synced} openStrength={openStrength} />}
        {tab === "calendario" && <Calendar core={core} act={act} openStrength={openStrength} />}
        {tab === "entrenar" && <Train core={core} act={act} openStrength={openStrength} />}
        {tab === "progreso" && <Progress core={core} act={act} openProfile={() => ir("/perfil/ajustes")} />}
        {tab === "perfil" && <Profile core={core} act={act} synced={synced} />}
      </>}
      {status}
    </>
  )
}

/** Una dirección que no existe (R2 §5.1): lo dice y lleva a Hoy, o a la portada sin datos. */
function NotFound({ home }: { home: string }) {
  // El servidor responde con la app a cualquier dirección: que los buscadores no guarden las que no existen
  useEffect(() => {
    const robots = Object.assign(document.createElement("meta"), { name: "robots", content: "noindex" })
    document.head.append(robots)
    return () => robots.remove()
  }, [])
  return (
    <main className="wide">
      <h1>No encontrado</h1>
      <p className="muted">Esta dirección no existe en Brivel.</p>
      <div className="row"><button className="primary" onClick={() => ir(home)}>{home === "/hoy" ? "Ir a Hoy" : "Ir a la portada"}</button></div>
    </main>
  )
}
