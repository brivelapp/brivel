// Perfil de la web, como ProfileScreen.kt y ProfileView.swift: se guarda solo. Conexiones y datos, en Ajustes aparte
import { useState, type ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import type { Act } from "./Today"
import { SyncCard } from "./Sync"
import type { NoticeData } from "./Notice"
import { GarminCard } from "./Garmin"
import { IntervalsCard } from "./Intervals"
import { GearCard } from "./Activities"
import { CheckList, Fold, LEVEL_CHOICES, RowButton, SPORT_NAME, STRENGTH_CHOICES, Split, SubScreen, useAncho, WeekBars, type Profile as ProfileData } from "./ProfileParts"
import { changeGoal, OtherRaces, Icon } from "./Today"
import { ir, useRuta, volver } from "./ruta"
import { clearKeys } from "./sync"
import { disconnectGarmin } from "./garmin"
import { chevronLeft, chevronRight } from "./icons"

/** «3 días · 2 h 30 min»: los días con minutos y el total de la semana. */
const weekLine = (core: WebApp, days: Record<string, number>) => {
  const on = Object.values(days).filter((m) => m > 0)
  if (on.length === 0) return "Sin días puestos"
  return `${on.length} ${on.length === 1 ? "día" : "días"} · ${core.weekTime(JSON.stringify(days))}`
}


const gearLine = (core: WebApp) => {
  const n = (JSON.parse(core.gearJson()) as { rows: unknown[] }).rows.length
  return n === 0 ? "Ninguna todavía" : n === 1 ? "1 en tu material" : `${n} en tu material`
}

export function Profile({ core, act, synced }: { core: WebApp; act: Act; synced: (m: string | null, action?: NoticeData["action"]) => void }) {
  const profile: ProfileData = JSON.parse(core.profileJson())
  const save = (p: ProfileData) => act(() => core.saveProfileJson(JSON.stringify(p)))
  const [year, setYear] = useState<number | null>(profile.birthYear)
  const yearBad = year != null && year >= 1000 && !core.ageOk(year)
  const [, , sub, subpage] = useRuta().split("/")  // /perfil/<sub>: semana, objetivo, material o ajustes[/<subpage>]
  const settings = sub === "ajustes"
  const page = settings ? subpage : undefined  // dentro de Ajustes: garmin, intervals, dispositivos, aviso-de-salud o sobre-brivel
  const screen = settings ? undefined : sub  // pantalla propia de Perfil: semana, objetivo o material
  const wide = useAncho()
  const setPage = (p: string) => ir(`/perfil/ajustes/${p}`)
  const setScreen = (p: string) => ir(`/perfil/${p}`)

  const exportData = () => {
    const a = document.createElement("a")
    a.href = URL.createObjectURL(new Blob([core.exportJson()], { type: "application/json" }))
    a.download = core.exportFileName()
    a.click()
    URL.revokeObjectURL(a.href)
  }

  // En Ajustes › Tus datos, como en las apps (decisión 8 de Gabriel, R3c P6): antes estaba en el pie de cada pantalla
  const erase = async () => {
    if (!confirm(`¿Borrar todos tus datos? ${core.deleteAllText()}`)) return
    // Antes, Garmin: si no, su servidor seguiría mandando tus datos al relevo (UX-R03c-006); sin red no se borra nada
    if (core.garminConnected) {
      try { await disconnectGarmin(core) } catch { return act(() => { throw new Error(core.deleteGarminFailed) }) }
    }
    act(() => core.deleteAll(), "Datos borrados")
    clearKeys()
  }

  if (settings) {
    const titles: Record<string, string> = { garmin: "Garmin Connect™", intervals: "intervals.icu", dispositivos: "Otros dispositivos", "aviso-de-salud": "Aviso de salud", "sobre-brivel": "Sobre Brivel" }
    const back = () => volver(page ? "/perfil/ajustes" : "/perfil")
    // Abierto desde Progreso («Ir a Ajustes»), «‹» vuelve allí (volver) y lo dice, como ProfileScreen.kt
    const up = page ? "Ajustes" : history.state?.desde?.startsWith("/progreso") ? "Progreso" : "Perfil"
    const head = (
      <div className="row">
        <button className="back" aria-label={`Volver a ${up}`} onClick={back}><Icon src={chevronLeft} size={24} /></button>
        <h1>{page && !wide ? titles[page] : "Ajustes"}</h1>
      </div>
    )
    const detail = page && <>
        {page === "garmin" && <GarminCard core={core} onDone={synced} />}
        {page === "intervals" && <>
          <IntervalsCard core={core} onDone={synced} />
          <section className="module">
            <label className="row"><input type="checkbox" checked={profile.renameActivities !== false}
              onChange={(e) => save({ ...profile, renameActivities: e.target.checked })} /> Renombrar mis actividades</label>
            <p className="muted small-text">Les pone un título que dice lo que fueron.</p>
          </section>
        </>}
        {page === "dispositivos" && <SyncCard core={core} onDone={synced} />}
        {page === "aviso-de-salud" && <section className="module"><p className="muted small-text">{core.healthNotice}</p></section>}
        {/* Lo legal, como «Sobre Brivel» de las apps: el pie ya solo está en la portada (R3c P6, opción A) */}
        {page === "sobre-brivel" && <section className="module legal-links">
          <p>Gratis y de código abierto (AGPL-3.0). Sin pagos, sin anuncios.</p>
          <a href="/privacidad">Política de privacidad</a>
          <a href="/terminos">Términos</a>
          <a href="https://github.com/brivelapp/brivel">Código fuente</a>
        </section>}
    </>
    const groups = (
        <div className="settings">
          <SettingsGroup title="Conexiones">
            <SettingsRow name="Garmin Connect™" state={core.garminNeedsConsent ? "En pausa" : core.garminConnected ? "Conectado" : "Sin conectar"}
              on={core.garminConnected && !core.garminNeedsConsent} current={page === "garmin"} onClick={() => setPage("garmin")} />
            <SettingsRow name="intervals.icu" state={core.intervalsAthlete ? "Conectado" : "Sin conectar"} on={!!core.intervalsAthlete} current={page === "intervals"} onClick={() => setPage("intervals")} />
          </SettingsGroup>
          <SettingsGroup title="Tus datos">
            <SettingsRow name="Otros dispositivos" state={core.syncNeedsConsent ? "En pausa" : core.syncActive ? "Sincronizado" : "Solo aquí"}
              on={core.syncActive && !core.syncNeedsConsent} current={page === "dispositivos"} onClick={() => setPage("dispositivos")} />
            <SettingsRow name="Exportar mis datos" onClick={exportData} />
            <SettingsRow name="Borrar mis datos" danger onClick={erase} />
          </SettingsGroup>
          <SettingsGroup title="Sobre Brivel">
            <SettingsRow name="Aviso de salud" current={page === "aviso-de-salud"} onClick={() => setPage("aviso-de-salud")} />
            <SettingsRow name="Privacidad, términos y código" current={page === "sobre-brivel"} onClick={() => setPage("sobre-brivel")} />
          </SettingsGroup>
          <p className="muted small-text">Brivel {__APP_VERSION__}</p>
        </div>
    )
    if (wide) return <Split list={<>{head}{groups}</>} title={page ? titles[page] : undefined}>{detail}</Split>
    return <main className="wide">{head}{page ? detail : groups}</main>
  }

  const detail: Record<string, [string, ReactNode]> = {
    semana: ["Tu semana", <>
      <WeekBars core={core} days={profile.days} onCommit={(days) => save({ ...profile, days })} />
      <p className="muted small-text">Sin minutos, ese día es de descanso.</p>
    </>],
    objetivo: ["Objetivo", <>
      <section className="module"><h2>{core.goalLabel}</h2><p className="muted small-text">El plan se rehace al momento si lo cambias.</p></section>
      <button className="secondary" onClick={changeGoal}>Cambiar objetivo</button>
      <OtherRaces core={core} act={act} />
    </>],
    material: ["Zapatillas y bicis", <GearCard core={core} act={act} />],
  }
  const open = screen ? detail[screen] : undefined
  if (open && !wide) return <SubScreen title={open[0]} back={() => volver("/perfil")} backLabel="Volver a Perfil">{open[1]}</SubScreen>

  const list = <>
      <header className="page-head">
        <h1>Perfil</h1>
        <button className="settings-button" aria-label="Ajustes" onClick={() => ir("/perfil/ajustes")}>
          {/* Rueda: trazo de Lucide «settings» (ISC), el mismo que ic_settings.xml en Android */}
          <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z" />
            <circle cx="12" cy="12" r="3" />
          </svg>
        </button>
      </header>
      {/* Por secciones (2026-11-23): Tu semana, Objetivo y el material, en su pantalla; lo demás se elige aquí mismo */}
      <div className="stack tight">
        {/* Sin plan, deportes, semana, fuerza y nivel no cambian nada: se preguntan si un día pide un plan */}
        {!core.noPlan && <>
        <Fold title="Deportes" line={profile.cardio.filter((c) => SPORT_NAME[c]).map((c) => SPORT_NAME[c]).join(", ") || "Solo caminar"}>
          <CheckList label="Deportes" options={core.pickableCardio.map((c) => [c, SPORT_NAME[c]] as [string, string])} selected={profile.cardio}
            onToggle={(c) => save({ ...profile, cardio: [...core.toggleCardio(profile.cardio, c)] })} />
        </Fold>
        <RowButton title="Tu semana" value={weekLine(core, profile.days)} current={screen === "semana"} onClick={() => setScreen("semana")} />
        <Fold title="Fuerza" line={STRENGTH_CHOICES.find(([k]) => k === profile.strength)?.[1] ?? null}>
          <CheckList label="Fuerza" options={STRENGTH_CHOICES} selected={[profile.strength]} onToggle={(strength) => save({ ...profile, strength })} />
        </Fold>
        <Fold title="Tu nivel" line={LEVEL_CHOICES.find(([k]) => k === profile.level)?.[1] ?? null}>
          <CheckList label="Tu nivel" options={LEVEL_CHOICES} selected={[profile.level]} onToggle={(level) => save({ ...profile, level })} />
        </Fold>
        </>}
        <Fold title="Año de nacimiento" line={profile.birthYear ? String(profile.birthYear) : "Sin poner"}>
          <label className="field">Para calcular tus zonas de pulso
            <input inputMode="numeric" autoComplete="bday-year" value={year ?? ""} aria-invalid={yearBad || undefined}
              aria-describedby={yearBad ? "anio-error" : undefined} onChange={(e) => {
              const y = parseInt(e.target.value.replace(/\D/g, "").slice(0, 4)) || null
              setYear(y)
              if (y != null && core.ageOk(y)) save({ ...profile, birthYear: y })
            }} />
          </label>
          {yearBad && <p id="anio-error" className="caution-text">Hace falta tener al menos {core.minAge} años.</p>}
        </Fold>
        {core.goalLabel && <RowButton title="Objetivo" value={core.goalLabel} current={screen === "objetivo"} onClick={() => setScreen("objetivo")} />}
        <RowButton title="Zapatillas y bicis" value={gearLine(core)} current={screen === "material"} onClick={() => setScreen("material")} />
      </div>
  </>
  return wide ? <Split list={list} title={open?.[0]}>{open?.[1]}</Split> : <main className="wide">{list}</main>
}

/** Un grupo de Ajustes: título pequeño y una tarjeta con sus filas. */
function SettingsGroup({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="settings-group" aria-label={title}>
      <h2 className="settings-title">{title}</h2>
      <div className="settings-list">{children}</div>
    </section>
  )
}

/** Una fila de Ajustes: punto de estado, nombre y estado en una palabra; se toca entera. */
function SettingsRow({ name, state, on = false, danger = false, current = false, onClick }: { name: string; state?: string; on?: boolean; danger?: boolean; current?: boolean; onClick: () => void }) {
  return (
    <button className={`settings-row${danger ? " danger" : ""}`} aria-current={current ? "page" : undefined} onClick={onClick}>
      {state !== undefined && <span className={`dot${on ? " on" : ""}`} aria-hidden="true" />}
      <span className="settings-name">{name}</span>
      {state !== undefined && <span className={`settings-state${on ? " on" : ""}`}>{state}</span>}
      <span className="chev" aria-hidden="true"><Icon src={chevronRight} size={22} /></span>
    </button>
  )
}
