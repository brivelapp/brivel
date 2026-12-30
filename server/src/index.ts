// API de Brivel. /api/boveda guarda la copia cifrada de la sincronización (docs/SINCRONIZACION.md): el servidor no
// puede leerla. Sin CORS (la web es del mismo origen) y sin registrar cabeceras ni cuerpos: el token iría en ellos.

// Sin el tope de 1 MB (Gabriel, 2026-11-19): queda uno alto solo contra abusos; una copia normal ocupa pocos MB
const MAX_BYTES = 16 * 1024 * 1024
// Una copia nueva empieza pequeña y luego puede crecer hasta el tope: así llenar la base con cuentas falsas cuesta más
const MAX_NEW = 4 * 1024 * 1024
const CHUNK = 1024 * 1024  // D1 admite como mucho 2 MB por fila: la copia va en trozos (migrations/0002_trozos.sql)
const UNUSED_DAYS = 365  // copias sin subir ni bajar en 12 meses: se borran (política de privacidad, apartado 4)

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url)
    // Garmin Connect va en un Worker privado (su documentación es confidencial): se le pasa tal cual, con sus propios
    // límites, porque los envíos de Garmin no deben chocar con el límite por IP de la web
    if (pathname.startsWith("/api/garmin/")) return env.GARMIN ? env.GARMIN.fetch(request) : error(404, "No encontrado")
    const ip = request.headers.get("CF-Connecting-IP") ?? "local"
    if (!(await env.POR_IP.limit({ key: ip })).success) return error(429, "Muchos intentos seguidos: prueba dentro de un minuto.")

    // Lo mira la vigilancia (scripts/vigilar.mjs): responde, y le queda sitio para copias nuevas
    if (pathname === "/api/estado") {
      const { results, meta } = await env.DB.prepare("select 1 as ok").all<{ ok: number }>()
      return Response.json({ ok: results[0]?.ok === 1, sitio: meta.size_after < env.TOPE_BYTES }, { headers: { "Cache-Control": "no-store" } })
    }
    if (pathname !== "/api/boveda") return error(404, "No encontrado")

    const id = await account(request)
    if (!id) return error(401, "Falta el token de sincronización o no es válido")
    switch (request.method) {
      case "GET": {
        const row = await env.DB.prepare(`select version, datos, escritura, (select sum(length(t.datos)) from trozos t where t.id = b.id) as bytes
          from bovedas b where id = ?`).bind(id).first<{ version: number; datos: ArrayBuffer; escritura: string | null; bytes: number | null }>()
        if (!row) return error(404, "No hay copia: el código cambió o se borró")
        // Bajar también cuenta como uso; como mucho una escritura al día por copia
        const today = new Date().toISOString().slice(0, 10)
        await env.DB.prepare("update bovedas set usado = ? where id = ? and usado < ?").bind(new Date().toISOString(), id, today).run()
        const headers = { "Content-Type": "application/octet-stream", ETag: `"${row.version}"`, "Cache-Control": "no-store" }
        // Las copias de antes de los trozos siguen enteras en bovedas.datos
        if (row.bytes == null) return new Response(new Uint8Array(row.datos), { headers })
        return new Response(chunks(env, id, row.escritura, row.bytes), { headers })
      }
      case "PUT":
        return put(request, env, id, ip)
      case "DELETE":
        await env.DB.batch([
          env.DB.prepare("delete from trozos where id = ?").bind(id),
          env.DB.prepare("delete from bovedas where id = ?").bind(id),
        ])
        return new Response(null, { status: 204 })
      default:
        return error(405, "Método no permitido")
    }
  },

  // Cada día (wrangler.jsonc, triggers): borra las copias que ningún dispositivo ha usado en 12 meses
  async scheduled(_controller, env) {
    const cutoff = new Date(Date.now() - UNUSED_DAYS * 24 * 60 * 60 * 1000).toISOString()
    await env.DB.batch([
      env.DB.prepare("delete from trozos where id in (select id from bovedas where usado < ?)").bind(cutoff),
      env.DB.prepare("delete from bovedas where usado < ?").bind(cutoff),
    ])
  },
} satisfies ExportedHandler<Env>

/** If-None-Match: * crea la cuenta (versión 1); If-Match: "n" guarda la n + 1 solo si nadie subió antes. */
async function put(request: Request, env: Env, id: string, ip: string): Promise<Response> {
  // Content-Length obligatorio: así no se lee entero un cuerpo enorme antes de rechazarlo
  const declared = Number(request.headers.get("Content-Length"))
  if (!request.headers.has("Content-Length") || !Number.isInteger(declared)) return error(411, "Falta Content-Length")
  if (declared > MAX_BYTES) return error(413, "La copia pasa de 16 MB")
  const body = await request.arrayBuffer()
  if (body.byteLength === 0 || body.byteLength > MAX_BYTES) return error(413, "La copia está vacía o pasa de 16 MB")
  const write = crypto.randomUUID()  // esta subida: solo ella escribe sus trozos

  const now = new Date().toISOString()
  if (request.headers.get("If-None-Match") === "*") {
    if (body.byteLength > MAX_NEW) return error(413, "La primera copia no puede pasar de 4 MB")
    if (!(await env.ALTAS.limit({ key: ip })).success) return error(429, "Muchos intentos seguidos: prueba dentro de un minuto.")
    const { meta } = await env.DB.prepare("select 1").run()
    if (meta.size_after >= env.TOPE_BYTES) return error(507, "Ahora no se pueden crear copias nuevas: prueba más adelante.")
    const [created] = await env.DB.batch([
      env.DB.prepare("insert into bovedas (id, version, datos, usado, escritura) values (?, 1, x'', ?, ?) on conflict (id) do nothing")
        .bind(id, now, write),
      ...chunkWrites(env, id, write, body),
    ])
    return created.meta.changes === 1 ? saved(201, 1) : error(409, "Ya hay una copia: descárgala y combina")
  }
  const match = /^"(\d+)"$/.exec(request.headers.get("If-Match") ?? "")
  if (!match) return error(428, "Falta If-Match o If-None-Match")
  if (!(await env.SUBIDAS.limit({ key: id })).success) return error(429, "Muchos intentos seguidos: prueba dentro de un minuto.")
  const version = Number(match[1])
  // Atómico (un lote es una transacción): si otro dispositivo subió antes, la versión ya no coincide, no cambia
  // ninguna fila y los trozos, que exigen la marca de esta subida, tampoco
  const [updated] = await env.DB.batch([
    env.DB.prepare("update bovedas set version = ?, datos = x'', usado = ?, escritura = ? where id = ? and version = ?")
      .bind(version + 1, now, write, id, version),
    ...chunkWrites(env, id, write, body),
  ])
  return updated.meta.changes === 1 ? saved(200, version + 1) : error(409, "Otro dispositivo subió antes: descarga y combina")
}

/** Cambia los trozos de la cuenta por los de `body`, solo si la fila de bovedas lleva la marca de esta subida. */
function chunkWrites(env: Env, id: string, write: string, body: ArrayBuffer): D1PreparedStatement[] {
  const mine = "exists (select 1 from bovedas where id = ? and escritura = ?)"
  const out = [env.DB.prepare(`delete from trozos where id = ? and ${mine}`).bind(id, id, write)]
  for (let n = 0; n * CHUNK < body.byteLength; n++) {
    out.push(env.DB.prepare(`insert into trozos (id, n, datos) select ?, ?, ? where ${mine}`)
      .bind(id, n, body.slice(n * CHUNK, (n + 1) * CHUNK), id, write))
  }
  return out
}

/**
 * Los trozos de la copia, de uno en uno: entera, una de 16 MB no cabe varias veces en la memoria del Worker. Todos llevan
 * la marca de la misma subida: si otro dispositivo sube a mitad, la descarga se corta y el cliente vuelve a empezar.
 */
function chunks(env: Env, id: string, write: string | null, bytes: number): ReadableStream {
  let n = 0
  const source = new ReadableStream<Uint8Array>({
    async pull(controller) {
      const row = await env.DB.prepare("select datos from trozos where id = ? and n = ? and exists (select 1 from bovedas where id = ? and escritura = ?)")
        .bind(id, n, id, write).first<{ datos: ArrayBuffer }>()
      if (!row) return controller.error(new Error("La copia cambió a mitad de la descarga"))
      controller.enqueue(new Uint8Array(row.datos))
      n++
      if (n * CHUNK >= bytes) controller.close()
    },
  })
  return source.pipeThrough(new FixedLengthStream(bytes))
}

/** La cuenta es SHA-256 del token (32 bytes en base64url sin relleno); el token no se guarda. */
async function account(request: Request): Promise<string | null> {
  const token = /^Bearer ([A-Za-z0-9_-]{43})$/.exec(request.headers.get("Authorization") ?? "")?.[1]
  if (!token) return null
  const bytes = Uint8Array.from(atob(token.replace(/-/g, "+").replace(/_/g, "/") + "="), (c) => c.charCodeAt(0))
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes))
  return Array.from(hash, (b) => b.toString(16).padStart(2, "0")).join("")
}

const saved = (status: number, version: number) =>
  new Response(null, { status, headers: { ETag: `"${version}"`, "Cache-Control": "no-store" } })

const error = (status: number, message: string) =>
  Response.json({ error: message }, { status, headers: { "Cache-Control": "no-store" } })
