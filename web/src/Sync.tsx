import { useEffect, useState } from "react"
import type { WebApp } from "brivel-shared"
import { clearKeys, saveKeys } from "./sync"
import { ir } from "./ruta"
import type { NoticeData } from "./Notice"
import { preguntar } from "./preguntar"

type View = "idle" | "create" | "join" | "code"

/** El texto ya viene en llano del núcleo (syncErrorText): aquí solo se pinta. */
export const errorText = (core: WebApp, e: unknown) => core.errorText(e, "sync")

// «Unirlo» (P8): el aviso de un 401 al sincronizar lleva a la vista de unirse con el código. Si la tarjeta aún no está
// pintada, lo recuerda `unirAlAbrir`; si ya lo está, la avisa el evento.
let unirAlAbrir = false
const UNIR = "brivel-unir"

/** La acción del aviso cuando el dispositivo ya no está unido a la copia; sin acción en cualquier otro error. */
export const rejoinAction = (core: WebApp, e: unknown): NoticeData["action"] =>
  e instanceof Error && e.message === core.syncUnlinkedText
    ? { label: core.syncRejoinAction, run: async () => {
      core.forgetSync()  // las llaves ya no valen: se olvidan y se escribe el código otra vez
      await clearKeys()
      unirAlAbrir = true
      dispatchEvent(new Event(UNIR))
      ir("/perfil/ajustes/dispositivos")
    } }
    : undefined

/** Las letras del código en grupos de tres mientras se escribe (como se enseña al apuntarlo). */
const grouped = (text: string) => text.replace(/[^a-z0-9]/gi, "").toUpperCase().match(/.{1,3}/g)?.join(" ") ?? ""

/**
 * Copia cifrada y otros dispositivos (docs/SINCRONIZACION.md). Opcional: sin activarla, todo sigue en este navegador.
 * Activar pide el consentimiento explícito para datos de salud (RGPD art. 9.2.a) y la edad mínima, sin marcar.
 */
export function SyncCard({ core, onDone, joinOnly = false }:
  { core: WebApp; onDone: (message: string | null, action?: NoticeData["action"]) => void; joinOnly?: boolean }) {
  // joinOnly: «Iniciar sesión» de la portada, directo a escribir el código
  const [view, setView] = useState<View>(joinOnly ? "join" : "idle")
  const [consent, setConsent] = useState(false)
  const [adult, setAdult] = useState(false)
  const [typed, setTyped] = useState("")
  const [code, setCode] = useState("")
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    const unir = () => { unirAlAbrir = false; setView("join") }
    if (unirAlAbrir) unir()
    addEventListener(UNIR, unir)
    return () => removeEventListener(UNIR, unir)
  }, [])

  const run = async (f: () => Promise<string | null>) => {
    setBusy(true)
    try {
      onDone(await f())
    } catch (e) {
      onDone(errorText(core, e), rejoinAction(core, e))
    }
    setBusy(false)
  }

  const create = () => run(async () => {
    const start = await core.createSync()
    setCode(start.code)  // antes de guardar: si IndexedDB falla, el código sigue a la vista para unirse después
    setView("code")
    await saveKeys(start.keys)
    return null
  })

  const join = () => run(async () => {
    await saveKeys(await core.joinSync(typed.replace(/ /g, "")))
    setView("idle")
    return "Sincronizado: se han juntado los datos de este navegador con los de la copia"
  })

  const forget = () => run(async () => {
    core.forgetSync()
    await clearKeys()
    return "Este navegador ya no sincroniza. La copia sigue en el servidor"
  })

  const erase = async () => await preguntar("¿Borrar la copia del servidor?", "Borrar", "Los demás dispositivos dejarán de sincronizar.") && run(async () => {
    await core.deleteSync()
    await clearKeys()
    return "Copia borrada del servidor. Tus datos siguen en este navegador"
  })

  if (view === "code") {
    return (
      <section className="module">
        <h3>Apunta tu código</h3>
        <p className="code mono">{code.match(/.{1,3}/g)?.join(" ")}</p>
        <p className="muted">Solo se enseña ahora. Lo necesitas para añadir otro dispositivo, y nadie puede recuperarlo.</p>
        <button className="primary" onClick={() => setView("idle")}>Ya lo he apuntado</button>
      </section>
    )
  }

  if (core.syncNeedsConsent) {
    return (
      <section className="module">
        <h3>Sincronización en pausa</h3>
        <p className="muted">{core.syncPolicyChanged}</p>
        <button className="primary" disabled={busy}
          onClick={() => run(async () => { core.acceptSyncPolicy(); return (await core.syncNow()) ?? "Sincronizado" })}>Acepto y sigo sincronizando</button>
        <div className="row wrap">
          <button className="link" disabled={busy} onClick={forget}>Dejar de sincronizar aquí</button>
          <button className="link" disabled={busy} onClick={erase}>Borrar la copia del servidor</button>
        </div>
      </section>
    )
  }

  if (core.syncActive) {
    return (
      <section className="module">
        <h3>Sincronización activada</h3>
        <p className="muted">Una copia cifrada en el servidor que solo tus dispositivos pueden leer.</p>
        <button className="primary" disabled={busy}
          onClick={() => run(async () => (await core.syncNow()) ?? "Sincronizado")}>Sincronizar ahora</button>
        <div className="row wrap">
          <button className="link" disabled={busy} onClick={forget}>Dejar de sincronizar aquí</button>
          <button className="link" disabled={busy} onClick={erase}>Borrar la copia del servidor</button>
        </div>
      </section>
    )
  }

  if (view === "idle") {
    return (
      <section className="module">
        <h3>Usar en otros dispositivos</h3>
        <p className="muted">Opcional. Sin activarlo, tus datos siguen solo en este navegador.</p>
        <div className="row wrap">
          <button className="primary" onClick={() => setView("create")}>Activar</button>
          <button className="secondary" onClick={() => setView("join")}>Tengo un código</button>
        </div>
      </section>
    )
  }

  const joining = view === "join"
  return (
    <section className="module">
      <h3>{joining ? "Unirse con un código" : "Activar la sincronización"}</h3>
      {joining && (
        <>
          <label className="field">Código del otro dispositivo
            <input className="sync-code" autoComplete="off" autoCapitalize="characters" autoCorrect="off" spellCheck={false}
              inputMode="text" enterKeyHint="go" value={typed} onChange={(e) => setTyped(grouped(e.target.value))} />
          </label>
          <p className="muted small">Se juntan los datos de este navegador con los de la copia. Si solo probaste los datos de
            ejemplo, bórralos antes con «Borrar mis datos».</p>
        </>
      )}
      <label className="check">
        <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
        <span>Acepto que Brivel guarde en su servidor una copia cifrada de mis datos, también los de salud, para usarlos
          en mis dispositivos. Puedo retirarlo cuando quiera borrando la copia.
          {" "}<a href="/privacidad">Política de privacidad</a></span>
      </label>
      <label className="check">
        <input type="checkbox" checked={adult} onChange={(e) => setAdult(e.target.checked)} />
        <span>Tengo 14 años o más</span>
      </label>
      {!joining && (
        <p className="muted small">Nadie puede recuperar el código. Si lo pierdes y no te queda ningún dispositivo con
          Brivel, la copia se pierde; los datos de cada dispositivo siguen en él.</p>
      )}
      <div className="row wrap">
        <button className="primary" disabled={busy || !consent || !adult || (joining && !typed.trim())}
          onClick={joining ? join : create}>{joining ? "Unirse" : "Activar"}</button>
        <button className="secondary" disabled={busy} onClick={() => setView("idle")}>Cancelar</button>
      </div>
    </section>
  )
}
