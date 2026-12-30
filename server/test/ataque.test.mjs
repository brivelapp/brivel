// Ataques contra el servidor, siempre en local (`npm test`): nunca contra brivel.app, que gastaría el cupo diario de todos.
import { after, before, test } from "node:test"
import assert from "node:assert/strict"
import { randomBytes } from "node:crypto"
import { connect } from "node:net"
import { arrancar, newToken, prepararWeb } from "./arrancar.mjs"

const PORT = 8793  // no el 8798: es el de las pruebas del relevo
let s, limpiar
before(async () => { limpiar = prepararWeb(); s = await arrancar(PORT) })
after(() => { s?.parar(); limpiar?.() })

/** Una petición desde otra IP: cada prueba usa las suyas para no gastar los límites de las demás. */
let ips = 0
const otraIp = () => `203.0.113.${++ips}`
const call = (token, method, headers, body, ip) => fetch(`${s.url}/api/boveda`, { method, body,
  headers: { ...(token && { Authorization: `Bearer ${token}` }), ...(ip && { "CF-Connecting-IP": ip }), ...headers } })
const bytes = (n) => new Uint8Array(randomBytes(n))
const crear = (token, n = 5000, ip = otraIp()) => call(token, "PUT", { "If-None-Match": "*" }, bytes(n), ip)

test("cientos de peticiones seguidas: se frenan y la web sigue respondiendo", async () => {
  const ip = otraIp()
  const estados = await Promise.all(Array.from({ length: 300 }, () => fetch(`${s.url}/api/estado`, { headers: { "CF-Connecting-IP": ip } }).then((r) => r.status)))
  assert.ok(estados.filter((e) => e === 429).length >= 200, "frena")
  assert.ok(estados.every((e) => e === 200 || e === 429), [...new Set(estados)].join(" "))
  assert.equal((await fetch(`${s.url}/`)).status, 200)
  assert.equal((await fetch(`${s.url}/api/estado`, { headers: { "CF-Connecting-IP": otraIp() } })).status, 200, "otra persona no lo nota")
})

test("quince subidas a la vez sobre la misma versión: gana una y la copia queda entera", async () => {
  const token = newToken()
  assert.equal((await crear(token)).status, 201)
  const subidas = Array.from({ length: 15 }, () => bytes(1_500_000))
  const res = await Promise.all(subidas.map((b) => call(token, "PUT", { "If-Match": '"1"' }, b, otraIp())))
  const ganan = res.flatMap((r, i) => r.status === 200 ? [i] : [])
  assert.equal(ganan.length, 1, res.map((r) => r.status).join(" "))
  assert.ok(res.every((r) => [200, 409].includes(r.status)))
  const copia = Buffer.from(await (await call(token, "GET", {}, undefined, otraIp())).arrayBuffer())
  assert.ok(copia.equals(Buffer.from(subidas[ganan[0]])), "lo guardado es de una sola subida, sin mezclar trozos")
})

test("bajar mientras otro sube: llega una copia entera o un corte, nunca una mezcla", async () => {
  const token = newToken()
  let actual = bytes(3_300_000)
  assert.equal((await call(token, "PUT", { "If-None-Match": "*" }, actual, otraIp())).status, 201)
  for (let v = 1; v <= 4; v++) {
    const nueva = bytes(3_300_000)
    const baja = call(token, "GET", {}, undefined, otraIp()).then(async (r) => ({ v: r.headers.get("etag"), b: Buffer.from(await r.arrayBuffer()) }), () => null).catch(() => null)
    const sube = await call(token, "PUT", { "If-Match": `"${v}"` }, nueva, otraIp())
    assert.equal(sube.status, 200)
    const copia = await baja
    if (copia) assert.ok(copia.b.equals(Buffer.from(copia.v === `"${v}"` ? actual : nueva)), `versión ${copia.v}`)
    actual = nueva
  }
})

test("una copia nueva enorme no entra; una que ya existe puede crecer", async () => {
  const token = newToken()
  assert.equal((await crear(token, 4 * 1024 * 1024 + 1)).status, 413)
  assert.equal((await crear(token, 4 * 1024 * 1024)).status, 201)
  assert.equal((await call(token, "PUT", { "If-Match": '"1"' }, bytes(9_000_000), otraIp())).status, 200)
  assert.equal((await (await call(token, "GET", {}, undefined, otraIp())).arrayBuffer()).byteLength, 9_000_000)
})

test("peticiones torcidas: siempre una respuesta clara, nunca un 500", async () => {
  const token = newToken()
  assert.equal((await crear(token)).status, 201)
  const auth = { Authorization: `Bearer ${token}` }
  const raras = [
    ["GET", "/api/boveda", { Authorization: `bearer ${token}` }], ["GET", "/api/boveda", { Authorization: `Bearer ${token}=` }],
    ["GET", "/api/boveda", { Authorization: "Bearer " + "A".repeat(5000) }], ["GET", "/api/boveda", { Authorization: "Bearer ../../etc/passwd" }],
    ["GET", "/api/boveda?id=1'%20or%20'1'='1", auth], ["GET", "/api/boveda/", auth], ["GET", "//api/boveda", auth], ["GET", "/api/%2e%2e/boveda", auth],
    ["PUT", "/api/boveda", { ...auth, "If-Match": '"1"' }], ["PUT", "/api/boveda", { ...auth, "If-Match": '"99999999999999999999999"' }, "x"],
    ["PUT", "/api/boveda", { ...auth, "If-Match": '"-1"' }, "x"], ["PUT", "/api/boveda", { ...auth, "If-Match": 'W/"1"' }, "x"],
    ["PUT", "/api/boveda", { ...auth, "If-Match": "*" }, "x"], ["PUT", "/api/boveda", { ...auth, "If-None-Match": '"1"' }, "x"],
    ["POST", "/api/boveda", auth, "x"], ["PATCH", "/api/boveda", auth, "x"], ["OPTIONS", "/api/boveda", {}], ["HEAD", "/api/boveda", auth],
    ["GET", "/api/" + "a".repeat(8000), {}], ["GET", "/api/estado%00", {}],  // /api/garmin no: aquí no corre su Worker
  ]
  for (const [method, ruta, headers, body] of raras) {
    const r = await fetch(s.url + ruta, { method, body, headers: { ...headers, "CF-Connecting-IP": otraIp() }, redirect: "manual" })
    assert.ok(r.status < 500, `${method} ${ruta.slice(0, 60)} → ${r.status}`)
    assert.equal(r.headers.get("access-control-allow-origin"), null)
  }
  assert.equal((await call(token, "GET", {}, undefined, otraIp())).headers.get("etag"), '"1"', "nada de eso tocó la copia")
})

test("un cuerpo sin longitud, o con una mentira, no se lee entero", async () => {
  const token = newToken()
  const crudo = (texto) => new Promise((ok) => {
    const c = connect(PORT, "127.0.0.1", () => c.write(texto))
    let r = ""
    c.on("data", (d) => { r += d; c.end() }).on("close", () => ok(r)).on("error", () => ok(r))
    setTimeout(() => c.destroy(), 4000)
  })
  const cab = `PUT /api/boveda HTTP/1.1\r\nHost: x\r\nAuthorization: Bearer ${token}\r\nIf-None-Match: *\r\nCF-Connecting-IP: ${otraIp()}\r\n`
  assert.match(await crudo(`${cab}Transfer-Encoding: chunked\r\n\r\n5\r\nhola!\r\n0\r\n\r\n`), /^(HTTP\/1\.1 411|$)/)
  // wrangler dev espera al cuerpo entero antes de llamar al Worker: aquí no contesta; en Cloudflare, 413
  assert.match(await crudo(`${cab}Content-Length: 999999999\r\n\r\n`), /^(HTTP\/1\.1 413|$)/)
  assert.doesNotMatch(await crudo(`${cab}Content-Length: -5\r\n\r\n`), /^HTTP\/1\.1 (5|2)/)
  assert.equal((await fetch(`${s.url}/api/estado`, { headers: { "CF-Connecting-IP": otraIp() } })).status, 200, "sigue en pie")
})

test("con la base casi llena no se crean copias, y las que hay siguen funcionando", async () => {
  const lleno = await arrancar(8794, { TOPE_BYTES: 300_000 })
  try {
    const url = `${lleno.url}/api/boveda`
    const put = (token, headers, n) => fetch(url, { method: "PUT", body: bytes(n), headers: { Authorization: `Bearer ${token}`, "CF-Connecting-IP": otraIp(), ...headers } })
    const token = newToken()
    assert.equal((await put(token, { "If-None-Match": "*" }, 400_000)).status, 201)
    assert.equal((await put(newToken(), { "If-None-Match": "*" }, 1000)).status, 507)
    assert.equal((await put(token, { "If-Match": '"1"' }, 500_000)).status, 200)
    assert.deepEqual(await (await fetch(`${lleno.url}/api/estado`, { headers: { "CF-Connecting-IP": otraIp() } })).json(), { ok: true, sitio: false })
  } finally { lleno.parar() }
})
