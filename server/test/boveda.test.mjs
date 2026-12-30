// Tests de /api/boveda contra `wrangler dev`, con una D1 local nueva en cada ejecución. `npm test`
import { after, before, test } from "node:test"
import assert from "node:assert/strict"
import { execFileSync, spawn } from "node:child_process"
import { createHash, randomBytes } from "node:crypto"
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs"
import { get } from "node:http"
import { tmpdir } from "node:os"
import { basename, join } from "node:path"

const PORT = 8797
const URL = `http://127.0.0.1:${PORT}/api/boveda`
const state = mkdtempSync(join(tmpdir(), "brivel-test-"))
let dev
const creados = []

before(async () => {
  // La web que sirve wrangler dev: en el CI web/dist está vacía; basta con _headers, una página y un asset con hash
  const dist = new globalThis.URL("../../web/dist/", import.meta.url).pathname
  mkdirSync(join(dist, "assets"), { recursive: true })
  copyFileSync(new globalThis.URL("../../web/public/_headers", import.meta.url).pathname, join(dist, "_headers"))
  // Lo que se crea aquí se borra en after(): un asset de prueba no debe acabar desplegado desde un web/dist sin recompilar
  for (const page of ["index.html", "privacidad.html"]) if (!existsSync(join(dist, page))) creados.push(join(dist, page))
  creados.push(join(dist, "assets", "prueba-abc123.js"))
  for (const f of creados) writeFileSync(f, f.endsWith(".js") ? "export {}" : `<!doctype html><title>${basename(f)}</title>`)
  execFileSync("npx", ["wrangler", "d1", "migrations", "apply", "brivel", "--local", "--persist-to", state], { stdio: "ignore" })
  dev = spawn("npx", ["wrangler", "dev", "--port", String(PORT), "--persist-to", state, "--test-scheduled"], { stdio: "ignore", detached: true })
  for (let i = 0; i < 60; i++) {
    try {
      if ((await fetch(`http://127.0.0.1:${PORT}/api/estado`)).ok) return
    } catch {}
    await new Promise((r) => setTimeout(r, 500))
  }
  throw new Error("wrangler dev no arrancó")
})

after(() => {
  process.kill(-dev.pid)  // el grupo entero: npx, wrangler y workerd
  rmSync(state, { recursive: true, force: true })
  for (const f of creados) rmSync(f, { force: true })
})

const newToken = () => Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString("base64url")
const call = (token, method = "GET", headers = {}, body) =>
  fetch(URL, { method, body, headers: { ...(token && { Authorization: `Bearer ${token}` }), ...headers } })
const block = (n = 4125) => new Uint8Array(randomBytes(n))

test("sin token o con uno mal formado: 401", async () => {
  assert.equal((await call(null)).status, 401)
  assert.equal((await call("corto")).status, 401)
})

test("crear, leer, actualizar y borrar", async () => {
  const token = newToken()
  assert.equal((await call(token)).status, 404)
  assert.equal((await call(token, "PUT", {}, block())).status, 428)  // sin If-Match ni If-None-Match

  const first = block()
  const created = await call(token, "PUT", { "If-None-Match": "*" }, first)
  assert.equal(created.status, 201)
  assert.equal(created.headers.get("ETag"), '"1"')
  assert.equal((await call(token, "PUT", { "If-None-Match": "*" }, block())).status, 409)  // ya existe

  const got = await call(token)
  assert.equal(got.status, 200)
  assert.equal(got.headers.get("ETag"), '"1"')
  assert.equal(got.headers.get("Access-Control-Allow-Origin"), null)  // sin CORS
  assert.deepEqual(new Uint8Array(await got.arrayBuffer()), first)

  const second = block(5 * 1024 * 1024 + 7)  // más de 2 MB, el tope de una fila de D1: va en trozos
  const updated = await call(token, "PUT", { "If-Match": '"1"' }, second)
  assert.equal(updated.status, 200)
  assert.equal(updated.headers.get("ETag"), '"2"')
  assert.equal((await call(token, "PUT", { "If-Match": '"1"' }, block())).status, 409)  // otro dispositivo subió antes
  assert.deepEqual(new Uint8Array(await (await call(token)).arrayBuffer()), second)

  assert.equal((await call(token, "DELETE")).status, 204)
  assert.equal((await call(token)).status, 404)
  assert.equal((await call(token, "PUT", { "If-Match": '"2"' }, block())).status, 409)  // ya no existe
})

test("cada token ve solo su copia", async () => {
  const [a, b] = [newToken(), newToken()]
  assert.equal((await call(a, "PUT", { "If-None-Match": "*" }, block())).status, 201)
  assert.equal((await call(b)).status, 404)
  assert.equal((await call(b, "DELETE")).status, 204)
  assert.equal((await call(a)).status, 200)
})

test("más de 16 MB: 413", async () => {
  const res = await call(newToken(), "PUT", { "If-None-Match": "*" }, block(16 * 1024 * 1024 + 1))
  assert.equal(res.status, 413)
})

test("sin CORS: el navegador no deja a otras webs usar la API", async () => {
  const res = await fetch(URL, { method: "OPTIONS", headers: { Origin: "https://otra.web", "Access-Control-Request-Method": "PUT" } })
  assert.equal(res.headers.get("Access-Control-Allow-Origin"), null)
})

// Lo mismo que hace el servidor: la cuenta es SHA-256 de los bytes del token
const accountOf = (token) => createHash("sha256").update(Buffer.from(token, "base64url")).digest("hex")
// shortcut: aquí wrangler dev a veces cierra la conexión ("other side closed") tras escribir en la D1 local desde
// otro proceso; un reintento al segundo. Solo en local: en producción la D1 tiene un solo escritor
const again = (...a) => call(...a).catch(() => new Promise((r) => setTimeout(r, 1000)).then(() => call(...a)))
const sql = (command) => JSON.parse(execFileSync("npx", ["wrangler", "d1", "execute", "brivel", "--local", "--persist-to", state,
  "--json", "--command", command], { encoding: "utf8" }))[0].results

test("bajar cuenta como uso y a los 12 meses sin uso se borra", async () => {
  const [old, recent] = [newToken(), newToken()]
  for (const t of [old, recent]) assert.equal((await call(t, "PUT", { "If-None-Match": "*" }, block())).status, 201)
  sql(`update bovedas set usado = '2025-01-01T00:00:00.000Z' where id = '${accountOf(old)}'`)
  sql(`update bovedas set usado = '2026-01-01T00:00:00.000Z' where id = '${accountOf(recent)}'`)
  assert.equal((await again(recent)).status, 200)  // la baja: ya cuenta como usada hoy
  assert.ok(sql(`select usado from bovedas where id = '${accountOf(recent)}'`)[0].usado > "2026-01-02")
  // Por node:http y sin reutilizar la conexión: con fetch, wrangler dev a veces la cierra ("other side closed").
  // Por /cdn-cgi/handler/scheduled y no /__scheduled: esa la sirve ya la web (not_found_handling en wrangler.jsonc)
  const status = await new Promise((ok, ko) => get({ host: "127.0.0.1", port: PORT, path: "/cdn-cgi/handler/scheduled?cron=0+3+*+*+*", agent: false },
    (r) => { r.resume(); r.on("end", () => ok(r.statusCode)) }).on("error", ko))
  assert.equal(status, 200)
  await new Promise((r) => setTimeout(r, 300))  // la tarea termina después de responder
  assert.equal((await again(old)).status, 404)
  assert.equal((await again(recent)).status, 200)
  assert.equal(sql(`select count(*) as n from trozos where id = '${accountOf(old)}'`)[0].n, 0)  // sus trozos, también
})

test("una copia de antes de los trozos se sigue leyendo y se puede actualizar", async () => {
  const token = newToken()
  sql(`insert into bovedas (id, version, datos, usado) values ('${accountOf(token)}', 3, x'0102', '2026-11-01T00:00:00.000Z')`)
  const got = await again(token)
  assert.equal(got.headers.get("ETag"), '"3"')
  assert.deepEqual(new Uint8Array(await got.arrayBuffer()), new Uint8Array([1, 2]))
  const next = block()
  assert.equal((await again(token, "PUT", { "If-Match": '"3"' }, next)).status, 200)
  assert.deepEqual(new Uint8Array(await (await again(token)).arrayBuffer()), next)
})

// El último: agota las altas de esta IP (5 por minuto; las pruebas de arriba ya gastaron 5)
test("límite de altas por IP: 429", async () => {
  const statuses = []
  for (let i = 0; i < 6; i++) statuses.push((await call(newToken(), "PUT", { "If-None-Match": "*" }, block())).status)
  assert.ok(statuses.includes(429), statuses.join(" "))
})

// Auditoría del 2026-12-02: sin HSTS, y el JS de 1,9 MB se revalidaba en cada carga (web/public/_headers)
test("la web va solo por HTTPS, no se deja enmarcar y guarda los assets con hash un año", async () => {
  const page = await fetch(`http://127.0.0.1:${PORT}/`)
  assert.match(page.headers.get("strict-transport-security") ?? "", /max-age=31536000/)
  assert.equal(page.headers.get("x-frame-options"), "DENY")
  const asset = await fetch(`http://127.0.0.1:${PORT}/assets/prueba-abc123.js`)
  assert.equal(asset.status, 200)
  assert.match(asset.headers.get("cache-control") ?? "", /max-age=31536000, immutable/)
})

test("un archivo de assets que falta da 404 y no se guarda: si no, el navegador se quedaba un año con la web rota", async () => {
  const missing = await fetch(`http://127.0.0.1:${PORT}/assets/index-viejo.js`)
  assert.equal(missing.status, 404)
  assert.equal(missing.headers.get("cache-control"), "no-store")
})

// Rutas de la web (web/src/ruta.ts, auditoría UX del 2026-12-03): una dirección de la app, abierta en el navegador o al
// recargar, sirve index.html; las páginas legales y /api siguen igual (wrangler.jsonc, not_found_handling)
test("una dirección de la app sirve la web; las páginas legales y /api siguen igual", async () => {
  const nav = { "Sec-Fetch-Mode": "navigate", "Sec-Fetch-Dest": "document", Accept: "text/html" }
  const app = await (await fetch(`http://127.0.0.1:${PORT}/`, { headers: nav })).text()
  const page = await fetch(`http://127.0.0.1:${PORT}/perfil/ajustes/garmin`, { headers: nav })
  assert.equal(page.status, 200)
  assert.equal(await page.text(), app)
  const legal = await fetch(`http://127.0.0.1:${PORT}/privacidad`, { headers: nav })
  assert.equal(legal.status, 200)
  assert.notEqual(await legal.text(), app)
  const api = await fetch(`http://127.0.0.1:${PORT}/api/no-existe`, { headers: nav })
  assert.equal(api.status, 404)
  assert.deepEqual(await api.json(), { error: "No encontrado" })
})
