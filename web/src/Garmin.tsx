import { useEffect, useState } from "react"
import type { WebApp } from "brivel-shared"
import { disconnectGarmin, finishGarmin, pullGarmin, startGarmin } from "./garmin"
import { preguntar } from "./preguntar"

// Nombre completo de la app y su icono, como piden las normas de marca de Garmin al conectar
const GarminTitle = ({ text = "Garmin Connect™" }: { text?: string }) => (
  <h3 className="row garmin-title"><img src="/garmin-connect.png" alt="" width={28} height={28} />{text}</h3>
)


/**
 * Garmin Connect™ (política de privacidad, apartado 5). Opcional y en pruebas. Conectar pide el consentimiento
 * explícito para datos de salud (RGPD art. 9.2.a) y la edad mínima, sin marcar, como la sincronización.
 */
export function GarminCard({ core, onDone }: { core: WebApp; onDone: (message: string | null) => void }) {
  const [asking, setAsking] = useState(false)
  const [consent, setConsent] = useState(false)
  const [adult, setAdult] = useState(false)
  const [busy, setBusy] = useState(false)

  const run = async (f: () => Promise<string | null>) => {
    setBusy(true)
    try {
      onDone(await f())
    } catch (e) {
      onDone(core.errorText(e, "garmin"))
    }
    setBusy(false)
  }
  useEffect(() => {
    // De vuelta de la pantalla de permisos de Garmin
    if (location.hash.startsWith("#garmin=")) {
      const code = location.hash.slice("#garmin=".length)
      history.replaceState(null, "", location.pathname)
      run(async () => { await finishGarmin(core, code); await pullGarmin(core); return "Garmin conectado: los datos llegan cuando sincronices el reloj" })
    }
  }, [])

  const since = core.garminSyncedAt()
  if (core.garminConnected) {
    return (
      <section className="module">
        <GarminTitle />
        {core.garminNeedsConsent ? <>
          <h4>{core.garminPausedTitle}</h4>
          <p className="muted">{core.garminPolicyChanged} <a href="/privacidad#garmin">Política de privacidad</a></p>
          <button className="primary" disabled={busy}
            onClick={() => run(async () => { core.acceptGarminPolicy(); await pullGarmin(core); return "Garmin sigue conectado" })}>{core.garminAcceptText}</button>
        </> : <p className="muted">Conectado. {since ? `Último envío: ${core.dateLabel(since)}.` : "Aún no ha llegado nada: sincroniza el reloj."}
          {" "}Se actualiza solo al abrir Brivel y al volver a esta pestaña.</p>}
        <button className="link" disabled={busy} onClick={async () => await preguntar("¿Desconectar Garmin?", "Desconectar", "Se desconecta en todos tus dispositivos: el servidor borra al momento lo pendiente y deja de recibir tus datos. Lo ya descargado se queda.")
          && run(async () => { await disconnectGarmin(core); return "Garmin desconectado" })}>Desconectar Garmin</button>
      </section>
    )
  }
  if (!asking) {
    return (
      <section className="module">
        <GarminTitle />
        <p className="muted">Opcional y en pruebas. Tus actividades con su recorrido, sueño, pasos, pulso en reposo y variabilidad del pulso
          del reloj, para adaptar tu plan.</p>
        <button className="secondary" onClick={() => setAsking(true)}>Conectar Garmin Connect™</button>
      </section>
    )
  }
  return (
    <section className="module">
      <GarminTitle text="Conectar Garmin Connect™" />
      <p className="muted small">Garmin manda tus datos al servidor de Brivel, que los cifra al llegar para tus dispositivos
        y los borra en cuanto uno los descarga (o a los 30 días). Brivel no puede leerlos ni los vende. Si sincronizas, la
        conexión vale para todos tus dispositivos.</p>
      <label className="check">
        <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
        <span>Acepto que Brivel reciba mis datos de Garmin, también los de salud y el recorrido de mis actividades, para
          enseñármelos y adaptar mi plan. Puedo retirarlo cuando quiera desconectando. {" "}<a href="/privacidad#garmin">Política de privacidad</a></span>
      </label>
      <label className="check">
        <input type="checkbox" checked={adult} onChange={(e) => setAdult(e.target.checked)} />
        <span>Tengo 14 años o más</span>
      </label>
      <div className="row wrap">
        <button className="primary" disabled={busy || !consent || !adult} onClick={() => run(async () => { await startGarmin(core); return null })}>Ir a Garmin</button>
        <button className="secondary" disabled={busy} onClick={() => setAsking(false)}>Cancelar</button>
      </div>
    </section>
  )
}
