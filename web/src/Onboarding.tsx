// Bienvenida con una pregunta por pantalla, como OnboardingView.swift y Onboarding.kt de las apps. Sin atajos.
import { useState, type ReactNode } from "react"
import type { WebApp } from "brivel-shared"
import { ChoiceCards, LEVEL_CHOICES, Choice, SportPicker, STRENGTH_CHOICES, WeekBars, type Profile } from "./ProfileParts"
import { chevronLeft } from "./icons"
import { Icon } from "./Today"

const QUESTIONS = 7  // objetivo, deportes, semana, fuerza, nivel, año y aviso de salud; sin plan, solo 3
const GOALS: [string, string, string][] = [
  ["RACE", "Preparar una carrera", "Con fecha: carrera, bici, natación, triatlón…"],
  ["FITNESS", "Cardio y salud", "Sobre todo cardio (unas 5 h a la semana) y 2 o 3 días de fuerza."],
  ["STRENGTH", "Fuerza y músculo", "Sobre todo pesas (3 o 4 días) y el cardio mínimo para la salud."],
]
const OWN: [string, string, string][] = [["OWN", "Ya tengo mi rutina", "Apuntas tus rutinas y tus series; Brivel guarda tu progreso."]]
const RACE_SPORTS: [string, string][] = [["running", "Carrera a pie"], ["cycling", "Bici"], ["swimming_pool", "Natación"],
  ["triathlon", "Triatlón"], ["duathlon", "Duatlón"]]
const PRIORITIES: [string, string][] = [["A", "Principal"], ["B", "Importante"], ["C", "Preparatoria"]]

interface Race { name: string; sport: string; date: string; priority: string; distanceKm: number | null; trail: boolean }

function Question({ number, total = QUESTIONS, title, subtitle, onBack, next = "Siguiente", nextEnabled = true, onNext, children }: {
  number: number; total?: number; title: string; subtitle?: string; onBack?: () => void; next?: string; nextEnabled?: boolean
  onNext: () => void; children: ReactNode
}) {
  return (
    <main className="question">
      <div className="row">
        {onBack && <button className="back" aria-label="Atrás" onClick={onBack}><Icon src={chevronLeft} size={24} /></button>}
        {number > 0 && (
          <div className="step-bar" role="img" aria-label={`Paso ${number} de ${total}`}>
            {Array.from({ length: total }, (_, i) => <span key={i} className={i < number ? "on" : ""} />)}
          </div>
        )}
      </div>
      <h1 className="question-title">{title}</h1>
      {subtitle && <p className="muted">{subtitle}</p>}
      <div className="stack">{children}</div>
      <button className="primary next" disabled={!nextEnabled} onClick={onNext}>{next}</button>
    </main>
  )
}

/** Lo que pregunta «Preparar una carrera», dentro de su tarjeta. */
function RaceFields({ race, change, min }: { race: Race; change: (r: Race) => void; min: string }) {
  const [km, setKm] = useState(race.distanceKm == null ? "" : String(race.distanceKm).replace(".", ","))  // el texto aparte: con el número, la coma se borraba al teclearla
  return (
    <>
      <label className="field">Nombre de la carrera
        <input value={race.name} placeholder="Maratón de Valencia" onChange={(e) => change({ ...race, name: e.target.value })} />
      </label>
      <Choice label="Deporte" options={RACE_SPORTS} value={race.sport} onChange={(sport) => change({ ...race, sport })} />
      <label className="field">Fecha
        <input type="date" min={min} value={race.date} onChange={(e) => change({ ...race, date: e.target.value })} />
      </label>
      <label className="field">Distancia en km (opcional)
        <input inputMode="decimal" placeholder="42,2" value={km} onChange={(e) => {
          setKm(e.target.value)
          change({ ...race, distanceKm: parseFloat(e.target.value.replace(",", ".")) || null })
        }} />
      </label>
      {race.sport === "running" && (
        <label className="check"><input type="checkbox" checked={race.trail}
          onChange={(e) => change({ ...race, trail: e.target.checked })} /><span>Es por montaña (trail)</span></label>
      )}
      <Choice label="Prioridad" options={PRIORITIES} value={race.priority} onChange={(priority) => change({ ...race, priority })} />
    </>
  )
}

/**
 * Primera vez: siete preguntas. Con perfil (al cambiar de objetivo), solo el objetivo. `onExit`, el «Atrás» de la primera
 * pregunta: a la portada, o donde se estaba sin cambiar nada al cambiar de objetivo (R3c P1).
 */
export function Onboarding({ core, onExit, onDone }: { core: WebApp; onExit?: () => void; onDone: (error?: string) => void }) {
  const goalOnly = core.hasProfile
  const [step, setStep] = useState(1)
  const [goal, setGoal] = useState<string | null>(null)
  const [race, setRace] = useState<Race>({ name: "", sport: "running", date: "", priority: "A", distanceKm: null, trail: false })
  const [profile, setProfile] = useState<Profile>(() => JSON.parse(core.profileJson()))
  const [accepted, setAccepted] = useState(false)
  const today = new Date().toISOString().slice(0, 10)
  const raceOk = goal !== "RACE" || (race.name.trim() !== "" && race.date > today)
  const year = profile.birthYear
  const ageOk = year != null && core.ageOk(year)

  const own = goal === "OWN"  // sin plan: solo el año y el aviso de salud
  const total = own ? 3 : QUESTIONS
  const finish = () => {
    try {
      if (own && !goalOnly) core.startWithoutPlan(year ?? null)
      else {
        if (!goalOnly) core.saveProfileJson(JSON.stringify(profile))
        core.setGoal(goal!, goal === "RACE" ? JSON.stringify({ ...race, name: race.name.trim() }) : null)
      }
      onDone()
    } catch (e) {
      onDone(core.errorText(e, null))
    }
  }

  switch (step) {
    case 1:
      return (
        <Question number={goalOnly ? 0 : 1} total={total} title="¿Cómo quieres usar Brivel?" subtitle="Podrás cambiarlo cuando quieras."
          onBack={onExit} next={goalOnly ? "Guardar objetivo" : "Siguiente"} nextEnabled={goal != null && raceOk}
          onNext={() => (goalOnly ? finish() : setStep(own ? 6 : 2))}>
          {/* Muestra B (2026-11-18): los objetivos con plan juntos y «sin plan» aparte, para que no parezca otro objetivo */}
          <p className="settings-title">Con un plan que Brivel ajusta cada día</p>
          <ChoiceCards options={GOALS} selected={goal} onSelect={setGoal} label="Objetivo con plan" inside={{ RACE: <RaceFields race={race} change={setRace} min={today} /> }} />
          <p className="settings-title">Sin plan</p>
          <ChoiceCards options={OWN} selected={goal} onSelect={setGoal} label="Sin plan" />
        </Question>
      )
    case 2:
      return (
        <Question number={2} title="¿Qué deportes haces?" subtitle="Si no marcas nada, el plan es de caminar."
          onBack={() => setStep(1)} onNext={() => setStep(3)}>
          <SportPicker core={core} cardio={profile.cardio} onChange={(cardio) => setProfile({ ...profile, cardio })} />
        </Question>
      )
    case 3:
      return (
        <Question number={3} title="¿Cuánto tiempo tienes cada día?" subtitle="Lo podrás cambiar cuando quieras."
          onBack={() => setStep(2)} nextEnabled={Object.values(profile.days).some((m) => m > 0)} onNext={() => setStep(4)}>
          <section className="module">
            <WeekBars core={core} days={profile.days} onCommit={(days) => setProfile({ ...profile, days })} />
          </section>
        </Question>
      )
    case 4:
      return (
        <Question number={4} title="¿Dónde haces fuerza?" subtitle="La fuerza ayuda a cualquier deporte y a la salud."
          onBack={() => setStep(3)} onNext={() => setStep(5)}>
          <ChoiceCards options={STRENGTH_CHOICES} selected={profile.strength} onSelect={(strength) => setProfile({ ...profile, strength })} label="Fuerza" />
        </Question>
      )
    case 5:
      return (
        <Question number={5} title="¿Cuánto entrenas ahora?" subtitle="Para empezar a tu medida." onBack={() => setStep(4)} onNext={() => setStep(6)}>
          <ChoiceCards options={LEVEL_CHOICES} selected={profile.level} onSelect={(level) => setProfile({ ...profile, level })} label="Nivel" />
        </Question>
      )
    case 6:
      return (
        <Question number={own ? 2 : 6} total={total} title="¿En qué año naciste?" subtitle={own ? "Hace falta para usar Brivel." : "Para calcular tus zonas de pulso."}
          onBack={() => setStep(own ? 1 : 5)}
          nextEnabled={ageOk} onNext={() => setStep(7)}>
          <label className="field">Año de nacimiento
            <input inputMode="numeric" autoComplete="bday-year" value={year ?? ""}
              onChange={(e) => setProfile({ ...profile, birthYear: parseInt(e.target.value.replace(/\D/g, "").slice(0, 4)) || null })} />
          </label>
          {year != null && year >= 1000 && !ageOk && <p className="caution-text">Hace falta tener al menos {core.minAge} años.</p>}
        </Question>
      )
    default:
      return (
        <Question number={own ? 3 : 7} total={total} title="Antes de empezar" onBack={() => setStep(6)} next={own ? "Empezar" : "Ver mi plan"}
          nextEnabled={accepted} onNext={finish}>
          <section className="state caution"><p>{core.healthNotice}</p></section>
          <label className="check"><input type="checkbox" checked={accepted} onChange={(e) => setAccepted(e.target.checked)} />
            <span>Lo he leído y entreno bajo mi responsabilidad</span></label>
        </Question>
      )
  }
}
