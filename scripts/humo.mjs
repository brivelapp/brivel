#!/usr/bin/env node
// Prueba de humo de la web y la API ya servidas: en local antes de desplegar y en brivel.app justo después
// (scripts/desplegar.sh), y cada poco para saber que sigue en pie. Pocas peticiones: no gasta el cupo ni crea copias.
//   node scripts/humo.mjs https://brivel.app [versión esperada, 0.2.N]
const [base = "https://brivel.app", version] = process.argv.slice(2)
const enVivo = base.startsWith("https://")
const fallos = []
const comprobar = (bien, que) => { if (!bien) fallos.push(que) }
const pedir = (ruta, o = {}) => fetch(base + ruta, { redirect: "manual", signal: AbortSignal.timeout(15_000), ...o })

async function web() {
  const portada = await pedir("/")
  const html = await portada.text()
  comprobar(portada.status === 200, `/ → ${portada.status}`)
  comprobar(html.includes("Content-Security-Policy"), "la portada va sin CSP")
  for (const [cabecera, valor] of [["strict-transport-security", /max-age=31536000/], ["x-frame-options", /DENY/], ["x-content-type-options", /nosniff/],
    ["content-security-policy", /frame-ancestors 'none'/], ["referrer-policy", /strict-origin/]])
    comprobar(valor.test(portada.headers.get(cabecera) ?? ""), `falta la cabecera ${cabecera}`)

  // Cada archivo que pide la página existe, es lo que dice ser y se guarda un año
  const archivos = [...html.matchAll(/(?:src|href)="(\/assets\/[^"]+)"/g)].map((m) => m[1])
  comprobar(archivos.length >= 2, "la portada no carga su JavaScript y su CSS")
  let codigo = ""
  for (const a of archivos) {
    const r = await pedir(a)
    const texto = await r.text()
    comprobar(r.status === 200, `${a} → ${r.status}`)
    comprobar(/immutable/.test(r.headers.get("cache-control") ?? ""), `${a} sin caché larga`)
    if (a.endsWith(".js")) { codigo += texto; comprobar(/javascript/.test(r.headers.get("content-type") ?? ""), `${a} no se sirve como JavaScript`) }
  }
  if (version) comprobar(codigo.includes(version), `la web no lleva la versión ${version}`)

  const falta = await pedir("/assets/no-existe-0.js")
  comprobar(falta.status === 404 && !/immutable/.test(falta.headers.get("cache-control") ?? ""), "un archivo que falta no da un 404 sin guardar")
  for (const ruta of ["/hoy", "/hoy/sesion/strength", "/calendario/plan", "/entrenar/rutinas", "/progreso/medallas", "/perfil/ajustes/garmin", "/iniciar-sesion", "/bienvenida"])
    comprobar((await pedir(ruta)).status === 200, `${ruta} no abre la app`)
  comprobar((await pedir("/no-existe")).status === 404, "una dirección que no existe no da 404")
  for (const [ruta, texto] of [["/privacidad", "Política de privacidad"], ["/terminos", "Términos"], ["/robots.txt", "agent"], ["/sitemap.xml", "urlset"]]) {
    const r = await pedir(ruta)
    comprobar(r.status === 200 && (await r.text()).includes(texto), `${ruta} no está como debe`)
  }
}

async function api() {
  const estado = await pedir("/api/estado").then((r) => r.json()).catch(() => null)
  comprobar(estado?.ok === true, "la API o su base de datos no responden")
  comprobar(estado?.sitio !== false, "la base de datos está casi llena: no se crean copias nuevas")
  const sinToken = await pedir("/api/boveda", { headers: { Origin: "https://otra.web" } })
  comprobar(sinToken.status === 401, `/api/boveda sin token → ${sinToken.status}`)
  comprobar(!sinToken.headers.get("access-control-allow-origin"), "la API deja leer a otras webs")
  if (!enVivo) return
  comprobar((await pedir("/api/garmin/inbox")).status === 401, "el relevo de Garmin no responde")
  const http = await fetch(base.replace("https:", "http:"), { redirect: "manual" })
  comprobar([301, 308].includes(http.status), `por http:// no pasa a https:// (${http.status})`)
}

await Promise.all([web(), api()]).catch((e) => fallos.push(`no responde: ${e.cause?.code ?? e.message}`))
console.log(fallos.length ? `✗ ${base}\n  ${fallos.join("\n  ")}` : `✓ ${base} está bien`)
process.exit(fallos.length ? 1 : 0)
