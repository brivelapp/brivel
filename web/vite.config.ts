import { defineConfig, type Plugin } from "vite"
import react from "@vitejs/plugin-react"
import { appendFileSync, copyFileSync, readFileSync, readdirSync } from "node:fs"

// La misma versión que las apps: 0.<menor>.<compilación>, con la menor del fichero VERSION y la compilación del CI
const VERSION = `${readFileSync("../VERSION", "utf8").trim()}.${process.env.GITHUB_RUN_NUMBER ?? "1"}`

// Solo scripts, estilos y fuentes propios, y conexiones solo a intervals.icu y a la propia API: un script ajeno no corre y, si corriera,
// no podría mandar la clave ni los datos de salud a otro sitio. Solo en el build: el servidor de desarrollo usa estilos en línea
const CSP = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self'",
  "font-src 'self'",
  "img-src 'self' data:",  // los iconos pequeños van incrustados como data:
  "connect-src 'self' https://intervals.icu",  // 'self': la sincronización (/api/boveda)
  "base-uri 'none'",
  "form-action 'none'",
].join("; ")

const csp = (): Plugin => ({
  name: "csp",
  apply: "build",
  transformIndexHtml: (html) =>
    html.replace('<meta charset="utf-8" />', `<meta charset="utf-8" />\n    <meta http-equiv="Content-Security-Policy" content="${CSP}" />`),
})

// Lo que Cloudflare necesita para servir la web sin pasar por el Worker (public/_redirects): la caché larga de cada archivo
// con hash, solo si existe, y la app también en 404.html
const publicar = (): Plugin => ({
  name: "publicar",
  apply: "build",
  closeBundle: () => {
    for (const f of readdirSync("dist/assets")) appendFileSync("dist/_headers", `/assets/${f}\n  Cache-Control: public, max-age=31536000, immutable\n`)
    copyFileSync("dist/index.html", "dist/404.html")
  },
})

// Los iconos de Pulso salen de iosApp/ (una sola copia en el repo); las fuentes de src/fuentes son las mismas en woff2. Base absoluta: con rutas de varios niveles
// (/entrenar/biblioteca, src/ruta.ts) una relativa pediría los archivos a /entrenar/assets/ (auditoría UX 2026-12-03)
// "ws": ktor (intervals.icu desde el núcleo) solo lo carga con import() dinámico en Node, nunca en el navegador
export default defineConfig({ plugins: [react(), csp(), publicar()], base: "/", server: { fs: { allow: [".."] } },
  define: { __APP_VERSION__: JSON.stringify(VERSION) },
  build: { rolldownOptions: { external: ["ws"] } } })
