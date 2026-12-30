// Lo común de las pruebas del servidor: `wrangler dev` con una D1 local nueva
import { execFileSync, spawn } from "node:child_process"
import { createHash, randomBytes } from "node:crypto"
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"

/** Arranca el Worker en `port`; `vars`: valores de wrangler.jsonc que cambian. Devuelve la dirección y cómo pararlo. */
export async function arrancar(port, vars = {}) {
  const cwd = new URL("..", import.meta.url).pathname  // server/, se llame desde donde se llame
  const state = mkdtempSync(join(tmpdir(), "brivel-test-"))
  execFileSync("npx", ["wrangler", "d1", "migrations", "apply", "brivel", "--local", "--persist-to", state], { stdio: "ignore", cwd })
  const dev = spawn("npx", ["wrangler", "dev", "--port", String(port), "--persist-to", state, "--test-scheduled",
    "--inspector-port", String(port + 1000),  // cada uno el suyo: con el de serie, el segundo no arranca
    ...Object.entries(vars).flatMap(([k, v]) => ["--var", `${k}:${v}`])], { stdio: "ignore", detached: true, cwd })
  const url = `http://127.0.0.1:${port}`
  const parar = () => { try { process.kill(-dev.pid, "SIGKILL") } catch {} ; rmSync(state, { recursive: true, force: true }) }
  for (let i = 0; i < 90; i++) {
    if (await fetch(`${url}/api/estado`).then((r) => r.ok, () => false)) return { url, state, parar }
    await new Promise((r) => setTimeout(r, 500))
  }
  parar()
  throw new Error("wrangler dev no arrancó")
}

export const newToken = () => randomBytes(32).toString("base64url")
export const accountOf = (token) => createHash("sha256").update(Buffer.from(token, "base64url")).digest("hex")

/**
 * La web que sirve wrangler dev: la construida o, si no hay (el CI la tiene vacía), una mínima con las mismas reglas de
 * public/. Devuelve lo creado, para borrarlo: un archivo de prueba no debe acabar desplegado.
 */
export function prepararWeb() {
  const web = new URL("../../web/", import.meta.url).pathname
  const dist = join(web, "dist")
  mkdirSync(join(dist, "assets"), { recursive: true })
  const creados = []
  const crear = (nombre, texto) => { creados.push(join(dist, nombre)); writeFileSync(join(dist, nombre), texto) }
  for (const f of ["_headers", "_redirects"]) if (!existsSync(join(dist, f))) { copyFileSync(join(web, "public", f), join(dist, f)); creados.push(join(dist, f)) }
  for (const f of ["index.html", "404.html", "privacidad.html"])
    if (!existsSync(join(dist, f))) crear(f, `<!doctype html><title>${f === "privacidad.html" ? f : "app"}</title>`)
  return () => creados.forEach((f) => rmSync(f, { force: true }))
}
