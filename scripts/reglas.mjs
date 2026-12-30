#!/usr/bin/env node
// Reglas de Brivel que se comprueban solas (CI y antes de cada commit): cada corrección que Gabriel ha tenido que repetir
// se convierte aquí en un fallo con su porqué y cómo arreglarlo, en vez de en otra línea de la memoria. Sin dependencias.
//   node scripts/reglas.mjs            revisa el repo (sale con 1 si algo incumple)
//   node scripts/reglas.mjs --probar   comprueba que cada regla caza su ejemplo malo y deja pasar el bueno
// Regla nueva: añade un objeto a REGLAS con `mal` y `bien`, y su origen (fecha y qué se corrigió).
import { execFileSync } from "node:child_process"
import { existsSync, readFileSync } from "node:fs"

/** Permisos del manifiesto que Google Play obliga a justificar por escrito y que no están en docs/PERMISOS_ANDROID.md. */
const PERMISOS_DOC = "docs/PERMISOS_ANDROID.md"
const sinJustificar = (manifiesto) => {
  const doc = existsSync(PERMISOS_DOC) ? readFileSync(PERMISOS_DOC, "utf8") : ""
  const pedidos = [...manifiesto.matchAll(/android\.permission\.(?:health\.)?([A-Z_0-9]+)/g)]
    .map(([, nombre]) => nombre).filter((n) => n.startsWith("READ_") || n.startsWith("WRITE_") || n.startsWith("FOREGROUND_SERVICE_"))
  // Con \b, porque READ_HEART_RATE es principio de READ_HEART_RATE_VARIABILITY: documentar el largo no vale por el corto
  return [...new Set(pedidos)].filter((n) => !new RegExp(`\\b${n}\\b`).test(doc))
}

/** Dónde acaba lo que abre en `i` («(», «{» o «[»), saltando cadenas y comentarios. */
function cierre(texto, i) {
  let nivel = 0
  for (; i < texto.length; i++) {
    const c = texto[i]
    if (c === '"') { for (i++; i < texto.length && texto[i] !== '"'; i++) if (texto[i] === "\\") i++ }
    else if (c === "/" && texto[i + 1] === "/") i = texto.indexOf("\n", i) < 0 ? texto.length : texto.indexOf("\n", i)
    else if ("({[".includes(c)) nivel++
    else if (")}]".includes(c) && --nivel === 0) return i + 1
  }
  return texto.length
}
const lineaDe = (texto, i) => texto.slice(0, i).split("\n").length
/** Los modificadores de SwiftUI encadenados desde `i`: `.font(…).buttonStyle(…)`, con saltos de línea y comentarios en medio. */
function modificadores(texto, i) {
  const punto = /(?:\s|\/\/[^\n]*\n)*\.\w+/y
  let fin = i
  for (;;) {
    punto.lastIndex = fin
    if (!punto.test(texto)) return texto.slice(i, fin)
    fin = punto.lastIndex
    while (/^ ?[({]/.test(texto.slice(fin, fin + 2)) && "({".includes(texto[fin] === " " ? texto[fin + 1] : texto[fin])) fin = cierre(texto, texto[fin] === " " ? fin + 1 : fin)
  }
}
/** Los bloques `{…}` que contienen la posición `i`, de dentro afuera: lo que los abre y los modificadores que llevan. */
function contenedores(texto, i) {
  const pila = []
  for (let k = 0; k < i; k++) {
    const c = texto[k]
    if (c === '"') { for (k++; k < i && texto[k] !== '"'; k++) if (texto[k] === "\\") k++ }
    else if (c === "/" && texto[k + 1] === "/") { const n = texto.indexOf("\n", k); if (n < 0) break; k = n }
    else if (c === "{") pila.push(k)
    else if (c === "}") pila.pop()
  }
  return pila.reverse().map((k) => ({ abre: texto.slice(texto.lastIndexOf("\n", k) + 1, k), lleva: modificadores(texto, cierre(texto, k)) }))
}
// Donde el sistema pone su propio estilo: barras, diálogos y menús
const DEL_SISTEMA = /ToolbarItem|\.toolbar\b|confirmationDialog|\.alert\(|titleVisibility:|isPresented: isPresented|\bMenu\b|contextMenu|menuItems|\bSection\b/
const ACCION_DE_PANTALLA = /^\(?"?\s*(Cerrar|Cancelar|Guardar|Listo|Salir|Terminar|Aceptar)\b"?\s*[,)<]?/
/** Cada botón de SwiftUI, entero: dónde está, lo que lleva dentro y sus modificadores. */
const botonesIos = (texto) => [...texto.matchAll(/(?<![\w.])Button(?= ?[({])/g)]
  .filter((m) => !/\/\//.test(texto.slice(texto.lastIndexOf("\n", m.index) + 1, m.index))).map((m) => {
    const dentro = m.index + "Button".length
    let fin = dentro
    for (;;) {
      const resto = /^ ?(?:label: ?)?(?=[({])/.exec(texto.slice(fin, fin + 9))
      if (!resto) break
      fin = cierre(texto, fin + resto[0].length)
    }
    return { en: m.index, cuerpo: texto.slice(dentro, fin), lleva: modificadores(texto, fin) }
  })
/** Líneas de los botones de SwiftUI que ni llevan un estilo de la casa ni lo heredan. */
const botonesSinEstiloIos = (texto) => botonesIos(texto).filter((b) => !b.lleva.includes(".buttonStyle(") &&
  !contenedores(texto, b.en).some((c) => c.lleva.includes(".buttonStyle(") || DEL_SISTEMA.test(c.abre))).map((b) => lineaDe(texto, b.en))
const accionesComoEnlaceIos = (texto) => botonesIos(texto).filter((b) => b.lleva.includes("TextActionStyle(") &&
  (ACCION_DE_PANTALLA.test(b.cuerpo) || ACCION_DE_PANTALLA.test(/label: \{\s*Text(\("[^"]*"\))/.exec(b.cuerpo)?.[1] ?? ""))).map((b) => lineaDe(texto, b.en))
/** Cada <button> de la web, entero: su etiqueta de apertura y el texto con el que empieza. */
const botonesWeb = (texto) => [...texto.matchAll(/<button\b/g)].map((m) => {
  let fin = m.index
  for (let nivel = 0; fin < texto.length; fin++) {
    if (texto[fin] === "{") nivel++
    else if (texto[fin] === "}") nivel--
    else if (texto[fin] === ">" && nivel === 0) break
  }
  return { en: m.index, abre: texto.slice(m.index, fin), texto: texto.slice(fin + 1, fin + 60).trim() }
})

/** Líneas de iPhone donde una barra fija corta lo que se desliza: con fondo liso, o fuera del ScrollView en su misma columna. */
function barrasQueCortanIos(texto) {
  const lisas = [...texto.matchAll(/\.safeAreaInset\(/g)].filter((m) => {
    const abre = texto.indexOf("{", cierre(texto, texto.indexOf("(", m.index)) - 1)
    return /background\(Palette\.(bg|surface|chip)\)/.test(texto.slice(abre, cierre(texto, abre)))
  })
  const fuera = [...texto.matchAll(/(?<![\w.])ScrollView(?= ?\{| ?\()/g)].filter((m) => !/horizontal/.test(texto.slice(m.index, m.index + 40)) && /\bVStack\b/.test(contenedores(texto, m.index)[0]?.abre ?? ""))
  return [...lisas, ...fuera].map((m) => lineaDe(texto, m.index))
}
/** Reglas de CSS pegadas a un borde con el color del fondo, de una tarjeta o de un chip. */
const barrasQueCortanWeb = (css) => [...css.matchAll(/[^{}]*\{([^{}]*)\}/g)]
  .filter(([, cuerpo]) => /position: (sticky|fixed)/.test(cuerpo) && /background(-color)?: var\(--(bg|surface|chip)\)/.test(cuerpo)).map((m) => lineaDe(css, m.index + m[0].indexOf("{")))

/** Una cadena de texto en el código (entre comillas o entre etiquetas JSX), no un comentario. */
const enTexto = (frase) => new RegExp(`["'\`>][^"'\`<\\n]*${frase}`, "i")
const ESCALA = "Escala única de Pulso (auditoría UX del 2026-12-03, R6 §3 y UX-R06-020; decisión 4 de Gabriel, 2026-12-09): 896 estilos a mano, 13 radios en Android, 11 en iOS y 21 en CSS"
const FUERA_DE_ESCALA = /fuera de la escala/
const INTERFAZ = /^(web\/src|androidApp\/src\/main|iosApp\/iosApp|shared\/src\/commonMain)\/.*\.(tsx?|kt|swift)$/

const REGLAS = [
  {
    id: "descripcion-repite-la-ficha",
    origen: "Gabriel, 2026-12-16: «dentro de los detalles de cada ejercicio aparece texto que no debería» (la descripción repetía material, forma de medirlo y músculos que la ficha ya enseña)",
    archivos: /^shared\/src\/commonMain\/.*\.kt$/,
    patron: /"(Se mide por|Material: |No necesita material|Trabaja sobre todo)/,
    mensaje: "La descripción del ejercicio repite lo que la ficha ya enseña aparte (material, medida, músculos). Deja solo qué es el movimiento y las notas de la variante (ExerciseGuide.describeExercise).",
    mal: `parts += "Se mide por tiempo"`, bien: `parts += it.second`,
  },
  {
    id: "color-suelto-web",
    origen: "Diseño Pulso: colores solo de los tokens, sin morado, con contraste revisado (2026-11-19)",
    archivos: /^web\/src\/.*\.tsx?$/,
    patron: /#[0-9a-fA-F]{6}\b|#[0-9a-fA-F]{3}\b(?![\w-])/,
    mensaje: "Color escrito a mano. Usa una variable de web/src/styles.css (:root); si no existe, créala allí con su versión oscura.",
    mal: `style={{ color: "#FFFFFF" }}`, bien: `style={{ color: "var(--on-ok)" }}`,
  },
  {
    id: "color-suelto-css",
    origen: "Diseño Pulso (2026-11-19)",
    archivos: /^web\/src\/.*\.css$/,
    patron: /^(?!\s*--)(?=.*#[0-9a-fA-F]{3,8}\b)/,
    mensaje: "Color escrito a mano fuera de los tokens. Defínelo como variable en :root (y en el tema oscuro) y usa var(--…).",
    mal: `.chip { background: #ECE7DC; }`, bien: `  --chip: #ECE7DC;`,
  },
  {
    id: "color-suelto-android",
    origen: "Diseño Pulso (2026-11-19)",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Theme\.kt$/,
    patron: /Color\(0x/,
    mensaje: "Color escrito a mano. Los colores viven en Theme.kt; usa el de MaterialTheme o añade el token allí.",
    mal: `color = Color(0xFFFFFFFF)`, bien: `color = Pulse.surface`,
  },
  {
    id: "recorrido-sin-mapa-de-fondo",
    origen: "Decisión de Gabriel del 2026-12-16 (AC-3): el recorrido se dibuja sin mapa de fondo; nada sale del móvil, ni una tesela pedida a un servidor",
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp)\/.*\.(tsx?|kt|swift)$/,
    patron: /openstreetmap|mapbox|maplibre|leaflet|MapKit|MKMapView|osmdroid|\{z\}\/\{x\}\/\{y\}|maps\.googleapis|GoogleMap\(/i,
    mensaje: "Mapa de fondo o teselas: el recorrido de Brivel no pide imágenes a ningún servidor (el núcleo da el dibujo, con inicio, fin, kilómetros y escala).",
    mal: `const url = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"`, bien: `<Recorrido a={a} modo={modo} punto={punto} />`,
  },
  {
    id: "recorrido-linea-suelta",
    origen: "AC-3 (2026-12-16): el recorrido era una línea de un solo color sin inicio, fin, kilómetros ni escala; el dibujo completo es <Recorrido>",
    archivos: /^web\/src\/.*\.tsx$/, excepto: /\/Recorrido\.tsx$/,
    patron: /<Line\b[^>]*lines=\{\[\w+\.track\]\}/,
    mensaje: "El recorrido como una línea suelta. Pinta <Recorrido> de Recorrido.tsx: color por ritmo o pulso con leyenda, inicio y fin, kilómetros, norte y escala.",
    mal: `<Line lines={[a.track]} height={100} label="Recorrido" />`, bien: `<Recorrido a={a} modo={modo} punto={punto} />`,
  },
  {
    id: "hoja-sin-sheet",
    origen: "Aviso con «Deshacer» bajo la hoja y el teclado en Android (tarjeta m-aviso-android, T2, 2026-12-15): la hoja es otra ventana",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Components\.kt$/,
    patron: /\bModalBottomSheet\(/,
    mensaje: "ModalBottomSheet suelto: el aviso del Scaffold raíz quedaría debajo. Usa Sheet(…) de Components.kt, que pinta el aviso dentro.",
    mal: `ModalBottomSheet(onDismissRequest = close) { … }`, bien: `Sheet(close) { … }`,
  },
  {
    id: "color-suelto-ios",
    origen: "Diseño Pulso (2026-11-19)",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, excepto: /\/Components\.swift$/,
    patron: /0x[0-9a-fA-F]{6}\b/,
    mensaje: "Color escrito a mano. Los colores viven en la paleta de Components.swift; añade el token allí.",
    mal: `Color(light: 0xFFFFFF, dark: 0x000000)`, bien: `Palette.surface`,
  },
  {
    id: "letra-en-px",
    origen: "Letra grande: la web en rem para crecer con la letra del navegador (ciclo-13, 2026-11-23)",
    archivos: /^web\/src\/.*\.css$/,
    patron: /font(-size)?:[^;]*\b\d+(\.\d+)?px/,
    mensaje: "Tamaño de letra en px: no crece con la letra del navegador. Ponlo en rem (16 px = 1rem).",
    mal: `.x { font-size: 14px; }`, bien: `.x { font-size: 0.875rem; }`,
  },
  // Escala única (R6 §3; decisión 4 de Gabriel, 2026-12-09): letra, espacio y radio solo con los tokens de Theme.kt,
  // Components.swift y :root de styles.css. Un valor fuera de la escala con motivo lleva «fuera de la escala: …» en la
  // línea. Lo que aún no se ha pasado a tokens (la sesión de fuerza, decisión 1) está en `tope`: trinquete por archivo.
  {
    id: "letra-suelta-android",
    origen: ESCALA,
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Theme\.kt$/, salvo: FUERA_DE_ESCALA,
    patron: /(?<!lineHeight = |letterSpacing = |[\d.])\b\d+(\.\d+)?\.sp\b/,
    mensaje: "Tamaño de letra suelto. Usa la escala de Theme.kt: Type.caption 12, label 13, secondary 14, body 15, headline 17, title 20, cardTitle 22, screenTitle 26, question 30, display 36; cifras Num.S 17, M 22, L 28, XL 48, far 64.",
    mal: `Text(item.title, fontSize = 24.sp)`, bien: `Text(item.title, fontSize = Type.cardTitle, lineHeight = 26.sp)`,
    tope: { "androidApp/src/main/kotlin/app/brivel/android/Figure.kt": 2 },
  },
  {
    id: "letra-suelta-ios",
    origen: ESCALA,
    archivos: /^iosApp\/iosApp\/.*\.swift$/, salvo: FUERA_DE_ESCALA,
    patron: /\.(ui|mono)\(\s*\d|\.system\(size:/,
    mensaje: "Tamaño de letra suelto. Usa la escala de Components.swift: .ui(.body), .mono(.caption), .num(.m) (TextSize y NumSize), o .screenTitle, .cardTitle, .section…; crece con el texto del sistema por relativeTo.",
    mal: `Text(title).font(.ui(16, .bold))`, bien: `Text(title).font(.ui(.headline, .bold))`,
    otros: [["iosApp/iosApp/X.swift", `Image(systemName: "gearshape").font(.system(size: 20))`, `Text(code).font(.num(.m, .semibold))`]],
  },
  {
    id: "letra-suelta-css",
    origen: ESCALA,
    archivos: /^web\/src\/.*\.css$/, salvo: FUERA_DE_ESCALA,
    patron: /^(?!\s*--).*\bfont(-size)?:[^;]*\d(\.\d+)?rem/,
    mensaje: "Tamaño de letra suelto. Usa var(--type-…) o var(--num-…) de :root (caption, label, secondary, body, headline, title, card-title, screen-title, question, display; num-s, num-m, num-l, num-xl, num-far).",
    mal: `h2 { font-size: 1.5rem; }`, bien: `h2 { font-size: var(--type-card-title); }`,
  },
  {
    id: "radio-suelto",
    origen: ESCALA,
    archivos: /^(androidApp\/src\/main\/.*\.kt|iosApp\/iosApp\/.*\.swift|web\/src\/.*\.css)$/, excepto: /\/Theme\.kt$/, salvo: FUERA_DE_ESCALA,
    patron: /RoundedCornerShape\([^)]*\d+(\.\d+)?\.dp|cornerRadius:\s*\d|^(?!\s*--).*border-radius:[^;]*\b[1-9]\d*px/,
    mensaje: "Radio suelto. Usa la escala: Radius.card 24, group 20, inset 16, badge 12, cell 8, mark 4, pill (cápsula) y sheet 28 (Theme.kt, Components.swift; en la web var(--radius-…)).",
    mal: `.clip(RoundedCornerShape(18.dp))`, bien: `.clip(RoundedCornerShape(Radius.inset))`,
    otros: [["iosApp/iosApp/X.swift", `.clipShape(RoundedRectangle(cornerRadius: 18))`, `.clipShape(RoundedRectangle(cornerRadius: Radius.inset))`],
      ["web/src/x.css", `.x { border-radius: 18px; }`, `.x { border-radius: var(--radius-inset); }`],
      ["web/src/x.css", `.x { border-radius: 7px; }`, `.garmin img { border-radius: 7px; }  /* fuera de la escala: el logotipo de Garmin lo pide así */`]],
  },
  {
    id: "espacio-suelto",
    origen: ESCALA,
    archivos: /^(androidApp\/src\/main\/.*\.kt|iosApp\/iosApp\/.*\.swift|web\/src\/.*\.css)$/, excepto: /\/Theme\.kt$/, salvo: FUERA_DE_ESCALA,
    patron: /\b(padding|spacedBy|PaddingValues)\([^)]*\b[1-9]\d*(\.\d+)?\.dp|\.padding\((\.[a-zA-Z]+,\s*)?[1-9]|\bspacing:\s*[1-9]|^(?!\s*--).*\b(padding|gap|row-gap|column-gap)(-[a-z-]+)?:[^;]*\b[1-9]\d*px/,
    mensaje: "Espacio suelto. Usa la escala: Space.hair 2, tight 4, text 6, row 8, inCard 10, group 12, cards 14, screenY 16, screenX 18, section 24, screenXWide 32 (Theme.kt, Components.swift; en la web var(--space-…)).",
    mal: `Column(Modifier.padding(horizontal = 20.dp))`, bien: `Column(Modifier.padding(horizontal = Space.screenX))`,
    otros: [["androidApp/src/main/X.kt", `Row(horizontalArrangement = Arrangement.spacedBy(10.dp))`, `Row(Modifier.padding(top = 0.dp), horizontalArrangement = Arrangement.spacedBy(Space.inCard))`],
      ["iosApp/iosApp/X.swift", `VStack(spacing: 14) { }.padding(.horizontal, 16)`, `VStack(spacing: 0) { }.padding(.horizontal, Space.screenX)`],
      ["web/src/x.css", `main { padding: 16px 18px; gap: 14px; }`, `main { width: calc(100% - 32px); padding: var(--space-screen-y) var(--space-screen-x); }`]],
    tope: { "androidApp/src/main/kotlin/app/brivel/android/Figure.kt": 1 },
  },
  {
    id: "alto-de-linea-en-px",
    origen: "Auditoría UX del 2026-12-03 (UX-R06-022): con la letra del navegador al 200 %, un alto de línea en px se queda fijo y las líneas se pisan",
    archivos: /^web\/src\/.*\.css$/,
    patron: /line-height:\s*\d+(\.\d+)?px/,
    mensaje: "Alto de línea en px: no crece con la letra. Ponlo sin unidad (1.2 en títulos, 1.4 en texto).",
    mal: `h2 { line-height: 28px; }`, bien: `h2 { line-height: 1.2; }`,
  },
  {
    id: "puerto-fijo-de-pruebas",
    origen: "Con el puerto 4173 fijo y `reuseExistingServer`, un worktree reusaba el servidor de otro y probaba SU web: la suite de T7 dio un fallo que era de la rama de d2 (2026-12-16)",
    archivos: /^(web\/playwright\.config\.ts|scripts\/.*\.sh)$/,
    patron: /127\.0\.0\.1:4173|--port\s+4173/,
    mensaje: "Puerto fijo para servir la web de las pruebas: con varios worktrees a la vez, uno acaba probando la web de otro sin avisar. Saca el puerto de la carpeta (hash de process.cwd(), como web/playwright.config.ts).",
    mal: `command: "npx vite preview --host 127.0.0.1 --port 4173 --strictPort"`, bien: "command: `npx vite preview --host 127.0.0.1 --port ${port} --strictPort`",
  },
  {
    id: "caracter-como-icono",
    origen: "Iconos de carácter («‹», «⋯», «−», «+», «✓», «↑», «↓», «→») que no pesan ni escalan como los SVG, y que el lector de pantalla lee mal (auditoría UX R5 §P6, UX-R06-012, UX-R09-016, UX-R10i-012; T7.4, 2026-12-16)",
    archivos: /^(web\/src\/.*\.(tsx|css)|androidApp\/src\/main\/.*\.kt|iosApp\/iosApp\/.*\.swift)$/,
    patron: /content:\s*"[‹›⋯✓↑↓→]|["'`>]\s*[‹›⋯✓↑↓→]\s*["'`<]|["'`>][−+]["'`<]|\w\s[‹›✓]["'`<]/,
    mensaje: "Un carácter suelto haciendo de icono. Usa el SVG (chevron_left, chevron_right, check, ellipsis, minus, plus, arrow_up, arrow_down, arrow_right): Icon en la web, Glyph en Android y en iOS.",
    mal: `<button className="back" onClick={volver}>‹</button>`, bien: `<button className="back" onClick={volver}><Icon src={chevronLeft} size={24} /></button>`,
    otros: [["androidApp/src/main/X.kt", `Text("⋯", color = Palette.muted)`, `Glyph(R.drawable.ic_ellipsis, label = "Más")`],
      ["iosApp/iosApp/X.swift", `Button("Detalles ›", action: open)`, `Button { open() } label: { Glyph(name: "chevron_right") }`]],
  },
  {
    id: "clic-sin-boton",
    origen: "«Algunos botones no se distinguen de labels sin acción» (2026-11-09)",
    archivos: /^web\/src\/.*\.tsx$/,
    // Una fila de tabla con su <button> dentro sí vale: el botón da el teclado y la fila, una zona de toque mayor
    patron: /<(div|span|p|li|strong|em|section|article|header|h[1-6]|img|label|td)\b[^>]*\sonClick=/,
    mensaje: "Clic en algo que no es un botón: no se ve que se pulsa ni llega con el teclado. Usa <button> (className \"text\", \"link\" o RowButton).",
    mal: `<span className="name" onClick={open}>`, bien: `<button className="link" onClick={open}>`,
  },
  {
    id: "aviso-fuera-de-notice",
    origen: "UX T2 (2026-12-08): un solo aviso en la web, que dura lo justo, no se va con el foco dentro y se anuncia (decisión 1 del director, R4 P-01)",
    archivos: /^web\/src\/.*\.tsx$/, excepto: /\/Notice\.tsx$/,
    patron: /role=["']status["']|(?<![.\w])alert\(/,
    mensaje: "Aviso hecho a mano. Lo que se dice tras una acción va por el aviso común (web/src/Notice.tsx): act(f, texto) o setMessage en App.tsx; si se puede deshacer, que lo diga el núcleo con undoable.",
    mal: `<p className="status" role="status">{message}</p>`, bien: `<Notice notice={notice} close={closeNotice} />`,
  },
  {
    id: "aviso-fuera-de-notice-android",
    origen: "UX T2 (2026-12-08): un solo aviso en Android, que dura 10 s con «Deshacer» y 4 s sin él, no se va con el foco dentro ni, con TalkBack, solo (decisión 1 del director, R4 P-01)",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Notice\.kt$/,
    patron: /\b(showSnackbar|SnackbarHost|Toast\.makeText)\(/,
    mensaje: "Aviso hecho a mano. Lo que se dice tras una acción va por el aviso común (Notice.kt): act.run(\"texto\") { … } o act.show(texto); si se puede deshacer, que lo diga el núcleo con undoable.",
    mal: `scope.launch { snackbar.showSnackbar(it) }`, bien: `act.show(it)`,
  },
  {
    id: "enlace-relativo-web",
    origen: "Rutas de la web (auditoría UX del 2026-12-03, R2 §5.4): desde /entrenar/rutinas, href=\"privacidad\" lleva a /entrenar/privacidad",
    archivos: /^web\/(src\/.*\.tsx|index\.html)$/,
    patron: /\s(href|src)="(?![a-z]+:|\/|#)/,
    mensaje: "Dirección relativa en la web: con rutas de varios niveles apunta a otro sitio. Empiézala por / (href=\"/privacidad\").",
    mal: `<a href="privacidad">Privacidad</a>`, bien: `<a href="/privacidad">Privacidad</a>`,
  },
  {
    id: "clic-sin-boton-android",
    origen: "«Algunos botones no se distinguen de labels sin acción» (2026-11-09)",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    patron: /\bText\([^\n]*\.clickable\b/,
    mensaje: "Texto suelto que se pulsa: no parece pulsable. Usa un botón (PrimaryButton, SecondaryButton, TextButton con LinkText) o una fila con RowChevron.",
    mal: `Text(c.name, modifier = Modifier.clickable { pick(c) })`, bien: `Row(Modifier.clickable { pick(c) }) { Text(c.name); RowChevron() }`,
  },
  {
    id: "boton-plain-ios",
    origen: "Nicklas, tester, 2026-12-22 (vídeo): un botón solo respondía si tocabas su texto. Con el estilo del sistema, el hueco entre el texto y el borde no se puede tocar, y nadie se acuerda de añadirlo a mano en cada etiqueta",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    patron: /\.buttonStyle\(\.(plain|borderless)\)/,
    mensaje: "Este estilo del sistema solo responde donde hay algo pintado: el hueco del botón no se puede tocar. Usa RowStyle() (Components.swift), que hace tocable todo el botón y al menos 44 × 44.",
    mal: `Button { open = r.id } label: { fila }.buttonStyle(.plain)`, bien: `Button { open = r.id } label: { fila }.buttonStyle(RowStyle())`,
  },
  {
    id: "accion-de-pantalla-como-enlace-android",
    origen: "Gabriel, 2026-12-30: «el icono de cerrar en entrenar sin rutina no tiene estilo, es una etiqueta a» y «que la regla revise todos los botones». Había 15 más: Cancelar, Listo y Cerrar",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    patron: /LinkText\("(Cerrar|Cancelar|Guardar|Listo|Salir|Terminar|Aceptar)"/,
    mensaje: "Cerrar, cancelar, guardar o terminar es un botón, no un enlace subrayado: PrimaryButton o SecondaryButton.",
    mal: `TextButton(onClick = close) { LinkText("Cancelar") }`, bien: `SecondaryButton("Cancelar", onClick = close)`,
  },
  {
    id: "boton-de-material-android",
    origen: "Gabriel, 2026-12-30: «que la regla revise todos los botones»",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    excepto: /\/Components\.kt$/,
    patron: /(?<![\w.])(Button|OutlinedButton|ElevatedButton|FilledTonalButton)\(/,
    mensaje: "Un botón de Material sin pasar por los de la casa: PrimaryButton, SecondaryButton o TonalButton (Components.kt).",
    mal: `OutlinedButton(onClick = save) { Text("Guardar") }`, bien: `SecondaryButton("Guardar", onClick = save)`,
  },
  {
    id: "dialogo-del-navegador",
    origen: "Gabriel, 2026-12-30: «revisa que el diseño sea cohesivo entre Android, iOS y web». La web preguntaba con la ventana del navegador («brivel.app dice…») y las apps con la suya",
    archivos: /^web\/src\/.*\.tsx?$/, ruta: "web/src/X.tsx",
    patron: /(?<![\w.])(?:window\.)?(?:confirm|alert|prompt)\(/,
    mensaje: "Pregunta con preguntar() (web/src/preguntar.ts), que lleva el aspecto de Brivel; un aviso va en act() (Notice).",
    mal: `onClick={() => confirm("¿Borrar?") && borrar()}`, bien: `onClick={async () => await preguntar("¿Borrar?", "Borrar") && borrar()}`,
  },
  {
    id: "dialogo-sin-superficie-android",
    origen: "2026-12-30: tres diálogos de Android salían con el color de Material y los demás con el de Brivel",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, ruta: "androidApp/src/main/X.kt",
    patron: /\bAlertDialog\((?!.*containerColor = Palette\.surface)/,
    mensaje: "Un AlertDialog lleva containerColor = Palette.surface en su primera línea.",
    mal: `AlertDialog(onDismissRequest = { open = false },`, bien: `AlertDialog(onDismissRequest = { open = false }, containerColor = Palette.surface,`,
  },
  {
    id: "interruptor-sin-nombre-android",
    origen: "2026-12-30: TalkBack leía «interruptor», sin decir de qué, en los cinco que había",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, ruta: "androidApp/src/main/X.kt",
    patron: /\bSwitch\((?!.*onCheckedChange = null)/,
    mensaje: "Un interruptor va en SwitchRow (Components.kt): se pulsa toda la fila y el lector de pantalla dice qué enciende.",
    mal: `Switch(timed, { timed = it })`, bien: `SwitchRow(timed, { timed = it }) { Text("Va por tiempo") }`,
  },
  {
    id: "int32-que-cierra-la-app",
    origen: "2026-12-30: Int32(n) cierra la app si n no cabe; los minutos de una sesión propia lo hacían con veinte cifras (Int de un Double enorme)",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, ruta: "iosApp/iosApp/X.swift", salvo: /restOverText\(secondsAgo/,
    patron: /\bInt32\((?!clamping:)/,
    mensaje: "Int32(clamping: n): sin eso, un número que no cabe cierra la app.",
    mal: `KotlinInt(int: Int32($0))`, bien: `KotlinInt(int: Int32(clamping: $0))`,
  },
  {
    id: "boton-que-no-se-ensancha-ios",
    origen: "2026-12-30: «Empezar», «Siguiente» y siete más salían como una píldora pequeña en iPhone y a todo el ancho en Android y la web",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, ruta: "iosApp/iosApp/X.swift",
    patron: /(?:Primary|Secondary)Style\([^)]*\)\)\.frame\(maxWidth: \.infinity\)/,
    mensaje: "Un .frame por fuera del botón lo centra, no lo ensancha: PrimaryStyle(wide: true).",
    mal: `Button("Empezar") { step = 1 }.buttonStyle(PrimaryStyle()).frame(maxWidth: .infinity)`, bien: `Button("Empezar") { step = 1 }.buttonStyle(PrimaryStyle(wide: true))`,
  },
  {
    id: "campo-del-sistema-ios",
    origen: "Gabriel, 2026-12-31: «no se siente bien integrado»; en oscuro, el campo del sistema era un rectángulo negro",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, ruta: "iosApp/iosApp/X.swift",
    patron: /\.roundedBorder/,
    mensaje: "El campo de Brivel: .fieldBox() (Components.swift).",
    mal: `TextField("Nombre", text: $name).textFieldStyle(.roundedBorder)`, bien: `TextField("Nombre", text: $name).fieldBox()`,
  },
  {
    id: "nombre-unico",
    origen: "2026-12-30: la misma cosa con dos nombres en pantalla («variabilidad cardiaca» y «variabilidad del pulso»; «Usar en otros dispositivos», que ya no es el nombre del menú)",
    archivos: /^(androidApp\/src\/main\/.*\.kt|iosApp\/(iosApp\/.*\.swift|project\.yml)|web\/src\/.*\.tsx|shared\/src\/commonMain\/.*\/app\/.*\.kt)$/, soloTexto: true,
    patron: /variabilidad card[ií]aca|«Usar en otros dispositivos»/i,
    mensaje: "Un solo nombre para cada cosa: «variabilidad del pulso» y «Otros dispositivos».",
    mal: `Text("tu variabilidad cardiaca")`, bien: `Text("tu variabilidad del pulso")`,
  },
  {
    id: "volcado-de-kotlin-ios",
    origen: "2026-12-30: la ficha del ejercicio de iPhone enseñaba «ExerciseCard(name=…)»: en Swift, `description` es el texto interno del objeto y el campo de Kotlin se llama `description_`",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, ruta: "iosApp/iosApp/X.swift",
    patron: /(?<!systemToday\(\))\.description\b/,
    mensaje: "`.description` de un objeto de Kotlin es su volcado interno. El campo se llama `description_` en Swift.",
    mal: `Text(card.description)`, bien: `Text(card.description_)`,
  },
  {
    id: "accion-subrayada",
    origen: "Gabriel, 2026-12-30: «sigue habiendo botones con etiquetas a directamente, como Editar, Quiero un plan de Brivel y Añadir a Hoy». La regla de antes solo miraba cerrar, cancelar y guardar",
    archivos: /^(iosApp\/iosApp\/.*\.swift|androidApp\/src\/main\/.*\.kt)$/,
    patron: /\.underline\(\)|TextDecoration\.Underline(?!.*\bWebLink\b)/,
    mensaje: "Subrayado, solo un enlace que abre una página web (Link en iOS, WebLink en Android). Una acción parece un botón: TextActionStyle en iOS, ActionButton con ActionText en Android.",
    mal: `Text("Editar").underline()`, bien: `TextButton(onClick, modifier) { Text(text, textDecoration = TextDecoration.Underline) }  // WebLink`,
  },
  {
    id: "accion-sin-capsula-android",
    origen: "Gabriel, 2026-12-30: «sigue habiendo botones con etiquetas a directamente, como Editar, Quiero un plan de Brivel y Añadir a Hoy». La regla de antes solo miraba cerrar, cancelar y guardar",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    excepto: /\/Components\.kt$/,
    patron: /^(?!.*(?:dismissButton|confirmButton)).*(?<![\w.])TextButton\(/,
    mensaje: "TextButton es solo texto: parece una etiqueta. Usa ActionButton { ActionText(…) }, o WebLink si abre una página. En los diálogos (confirmButton, dismissButton) sí vale.",
    mal: `TextButton(onClick = openGoal) { Text("Quiero un plan de Brivel") }`, bien: `ActionButton(onClick = openGoal) { ActionText("Quiero un plan de Brivel") }`,
  },
  {
    id: "toque-vacio-android",
    origen: "Auditoría UX del 2026-12-03 (UX-R09-002, R3a P2; T3): la tarjeta de cada widget era un botón con onClick = {}: TalkBack la anunciaba como botón, tocarla no hacía nada y su nombre tapaba el valor",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    patron: /\bonClick = \{\s*\}/,
    mensaje: "Un toque que no hace nada: se anuncia como botón y no lleva a ningún sitio. Que abra algo (el título del widget abre su sitio con nav.openWeb) o, si solo es para mantener pulsado, pointerInput { detectTapGestures(onLongPress = …) }.",
    mal: `.combinedClickable(onClick = {}, onLongClick = { menu = true })`, bien: `.combinedClickable(onClick = { nav.openWeb(target) }, onLongClick = { menu = true })`,
  },
  {
    id: "estado-sin-guardar-android",
    origen: "Auditoría UX del 2026-12-03 (UX-R10a-001 a 005, comprobado por R11): girar, el modo oscuro o la letra volvían a Hoy y perdían la subpantalla, la bienvenida, la serie y la rutina a medio escribir",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    patron: /\bvar \w+ by remember \{ mutable\w*StateOf(?!.*no se guarda)/,
    mensaje: "Estado de pantalla con remember: se pierde al girar, al cambiar el modo oscuro o la letra y si el sistema cierra la app. Usa rememberSaveable (un borrador @Serializable, con stateSaver = jsonSaver<T>()) y la subpantalla, en la ruta de Root (Nav.kt). Si no debe guardarse, dilo en la línea: // no se guarda: <motivo>.",
    mal: `var page by remember { mutableStateOf<String?>(null) }`, bien: `var now by remember { mutableLongStateOf(0L) }  // no se guarda: es el reloj`,
  },
  {
    id: "hoja-sin-proteccion-android",
    origen: "Auditoría UX del 2026-12-03 (UX-R10a-005, R4 P-10): los editores de rutina, sesión y material se cerraban al deslizar o con atrás y perdían lo escrito sin preguntar",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Components\.kt$/,
    patron: /\bModalBottomSheet\(/,
    mensaje: "Hoja de Material suelta: deslizar, tocar fuera o el atrás la cierran y se pierde lo escrito sin preguntar. Usa Sheet (Components.kt), con changed = <hay cambios> si lleva un formulario.",
    mal: `ModalBottomSheet(onDismissRequest = close) {`, bien: `Sheet(close, changed = r != start) {`,
  },
  {
    id: "garmin-fuera-del-repo",
    origen: "Gabriel, 2026-12-30: el repositorio describe Brivel, no valora a otras marcas ni cuenta trámites con ellas. Decir que Brivel se conecta con Garmin Connect sí vale",
    archivos: /^(README\.md|NOVEDADES\.md|docs\/.*\.md|shared\/src\/.*\.kt)$/,
    patron: /Connect\+|\bStarter\b|§ ?6\.6|aviso de 30 días|altas pausadas/,
    mensaje: "Las opiniones sobre otras marcas y los trámites con ellas no van en el repositorio, que es público: guárdalo fuera.",
    mal: `La queja más repetida es Connect+`, bien: `Brivel se conecta con Garmin Connect`,
  },
  {
    id: "ios-red-sin-runasync",
    origen: "Salir de la app justo después de «Enviar al reloj» cortaba la conexión (NSURLErrorDomain -1005, 2026-11-08)",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, excepto: /\/BrivelApp\.swift$/,
    // El permiso de notificaciones no usa la red: es la única tarea suelta permitida
    patron: /\bTask\s*\{(?![^\n]*Reminders\.requestAccess)/,
    mensaje: "Tarea suelta en una vista: si usa la red y el usuario sale de la app, iOS corta la conexión. Usa model.runAsync, que pide tiempo en segundo plano (beginBackgroundTask).",
    mal: `Task { try await model.core.sendToWatch() }`, bien: `Task { notifyOk = (try? await Reminders.requestAccess()) == true }`,
  },
  {
    id: "ios-cancelar-sin-preguntar",
    origen: "Auditoría UX del 2026-12-03 (UX-R10i-001): las hojas con formulario se cerraban al deslizar o con «Cancelar» y se perdía lo escrito",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    // Una hoja sin nada que perder (buscar y elegir) lo dice en la línea: `// sin formulario: …`
    patron: /Button\("Cancelar"\)\s*\{\s*dismiss\(\)\s*\}(?!.*\/\/ sin formulario)/,
    mensaje: "«Cancelar» que cierra la hoja sin mirar si hay cambios: con un formulario a medias se pierde lo escrito, y deslizar hacia abajo también la cierra. Usa keepsDraft(changed, asking:) de Components.swift y pregunta si hay cambios; si la hoja no tiene formulario, dilo con «// sin formulario: …» en esa línea.",
    mal: `.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } } }`,
    bien: `Button("Cancelar") { if changed { asking = true } else { dismiss() } }`,
  },
  {
    id: "ios-exito-en-alerta",
    origen: "UX T2 (2026-12-08): iOS decía cada éxito y cada error en una alerta «Vale» que había que cerrar (decisión 1 del director, R2, R4 P-01)",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    patron: /Button\("Vale"/,
    mensaje: "Lo que se dice tras una acción va por el Notice (model.run(texto) o model.show en BrivelApp.swift); un diálogo solo si pide decidir.",
    mal: `.alert(model.message ?? "", isPresented: $shown) { Button("Vale", role: .cancel) {} }`, bien: `model.run("Medida apuntada") { try model.core.logMeasure(kind: kind, value: v) }`,
  },
  {
    id: "objetivo-borrado-al-cambiar",
    origen: "Auditoría UX del 2026-12-03 (R3c P1, UX-R02-003, UX-R10a-007): «Cambiar objetivo» borraba el objetivo antes de elegir otro y la pregunta no tenía salida",
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp)\/.*\.(tsx?|kt|swift)$/,
    patron: /\babandonGoal\(/,
    mensaje: "Las apps no borran el objetivo para cambiarlo: abre la pregunta encima con su «Atrás» (Onboarding con leave, onExit en la web) y setGoal lo cambia al guardar.",
    mal: `TodayView(openGoal: { model.run { model.core.abandonGoal() } })`, bien: `TodayView(openGoal: { changingGoal = true })`,
  },
  {
    id: "meta-de-minutos-fija",
    origen: "Las pantallas decían «de 150» también a los menores, cuya meta es 420 (2026-11-26)",
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp)\/.*\.(tsx?|kt|swift)$/,
    patron: /(\bde|\/|>=?|<=?)\s*150\b(?!\s*(ms|px|dp))/,
    mensaje: "Meta de minutos escrita a mano: depende de la edad. Usa weekTarget (Hoy) o weeklyTarget/weeklyTargetNote (Progreso), que salen del núcleo.",
    mal: `<p>Cardio {m} de 150 min</p>`, bien: `<p>Cardio {m} de {screen.weekTarget} min</p>`,
  },
  {
    id: "texto-oms-entre-parentesis",
    origen: "«Quita el texto de (OMS) del inicio» (2026-11-23)",
    archivos: INTERFAZ,
    patron: enTexto("\\(OMS\\)"), soloTexto: true,
    mensaje: "«(OMS)» en un texto de la app: Gabriel lo quitó. Di la cifra sin la etiqueta (p. ej. «Cardio 25 de 150 min»).",
    mal: `"Cardio (OMS) 25 de 150 min"`, bien: `// minutos equivalentes (OMS)`,
  },
  {
    id: "texto-ritmo-comodo",
    origen: "«No me gusta el texto de ritmo cómodo»: ritmo en min/km, y pulso o vatios en bici (2026-11-18)",
    archivos: INTERFAZ,
    patron: enTexto("ritmo cómodo"), soloTexto: true,
    mensaje: "«Ritmo cómodo» no dice nada: da el ritmo en min/km (carrera) o el pulso/vatios (bici), del test inicial.",
    mal: `"Rodaje a ritmo cómodo"`, bien: `// nunca "recuperación" arriba y ritmo cómodo abajo`,
  },
  {
    id: "salud-no-sale",
    origen: "Auditoría UX del 2026-12-03 (UX-R08-019): el permiso de Apple Salud decía «Los datos no salen de tu iPhone» y con «Otros dispositivos» sí salen",
    archivos: /^(iosApp\/project\.yml|(web\/src|androidApp\/src\/main|iosApp\/iosApp|shared\/src\/commonMain)\/.*\.(tsx?|kt|swift))$/,
    patron: enTexto("no salen de tu|\\. Solo en este (móvil|iPhone)\\."), soloTexto: true,
    mensaje: "La copia cifrada de «Otros dispositivos» lleva también la salud: no prometas que no sale del dispositivo. Usa healthReadNote() de Texts.kt.",
    mal: `"Los datos no salen de tu iPhone."`, bien: `Text(healthReadNote("Health Connect", "móvil"))`,
  },
  {
    id: "ajustado-sin-ajuste",
    origen: "Auditoría UX del 2026-12-03 (UX-R01-002, R3a P1; T3): «Hoy ya está ajustado con tus respuestas o con los datos de tu reloj» salía en las tres plataformas sin respuestas ni reloj",
    archivos: INTERFAZ,
    patron: enTexto("ya está ajustad"), soloTexto: true,
    mensaje: "«Ya está ajustado» escrito en la app: solo es verdad si algo lo ajustó. Pinta readinessNote de TodayScreen (Screens.kt), que dice cada caso.",
    mal: `Text("Hoy ya está ajustado con tus respuestas o con los datos de tu reloj.")`, bien: `Text(screen.readinessNote)`,
  },
  {
    id: "salud-interpretada",
    origen: "Auditoría UX del 2026-12-03 (UX-R08-020): el glosario decía que el pulso en reposo alto «suele indicar cansancio o enfermedad»",
    archivos: INTERFAZ,
    patron: enTexto("suele indicar|tu cuerpo está (más )?cansado"), soloTexto: true,
    mensaje: "Brivel no interpreta valores de salud (no es un producto sanitario, docs/CUMPLIMIENTO.md): di qué es el dato y qué hace Brivel con él; para lo médico, remite al médico.",
    mal: `"Si sube varios días seguidos, suele indicar cansancio o enfermedad."`, bien: `"Tus pulsaciones en reposo, según tu reloj, frente a lo normal en ti."`,
  },
  {
    id: "nombre-entreno-libre",
    origen: "«Entreno libre» no se entiende solo (2026-11-23) y quedaba en Hoy, en el título de la sesión y en el Calendario; Gabriel decidió el nombre el 2026-12-09 (decisión 3, R8 P3)",
    archivos: INTERFAZ,
    // En un texto (tras comillas o `>` de JSX, no la flecha `->` ni un comentario al final); «nombre antiguo» en la línea: lo que migra lo viejo
    patron: /^(?!.*nombre antiguo).*?(?:["'`]|(?<![-=])>)[^"'`<>/\n]*\b(?:entreno libre|entrenamiento libre|entrenar fuerza|empieza en blanco)/i,
    soloTexto: true,
    mensaje: "Nombre retirado de la fuerza sin rutina. El botón es «Entrenar sin rutina» (NO_ROUTINE_ACTION) y la sesión, «Fuerza sin rutina» (NO_ROUTINE_NAME), de Texts.kt.",
    mal: `<button className="secondary" onClick={() => start(null)}>Entreno libre</button>`,
    bien: `<button className="secondary" onClick={() => start(null)}>{core.noRoutineAction}</button>`,
  },
  {
    id: "texto-rango-variante",
    origen: "UX-R08-005 y R8 P4: Gabriel eligió «Tu rango» el 2026-12-01 y convivían «tu rango habitual», «tu rango normal», «tu normal» y «lo normal en ti»",
    // El motor queda fuera: sus motivos tienen goldens y los cambia R8 en su tanda (shared/.../engine)
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp|shared\/src\/commonMain\/kotlin\/app\/brivel\/app)\/.*\.(tsx?|kt|swift)$/,
    patron: /(?:["'`]|(?<![-=])>)[^"'`<>\n]*\b(?:rango habitual|rango normal|tu normal|lo normal en ti|peor de lo normal)/i,
    soloTexto: true,
    mensaje: "Una sola forma: «Tu rango». El estado y su frase los da el núcleo (rangeText y rangeState en Charts.kt), no la pantalla.",
    mal: `rangeText = \`Dentro de tu rango habitual (\${range})\``,
    bien: `<span className="small">{m.rangeText}</span>`,
  },
  {
    id: "estado-por-etiqueta",
    origen: "UX-R08-006 y R8 P5: al renombrar «Forma» el aviso de Progreso dejó de salir en color, porque las tres pantallas comparaban el texto «Perdiendo forma»",
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp)\/.*\.(tsx?|kt|swift)$/,
    patron: /\.label\s*===?\s*["']/,
    mensaje: "El color y el comportamiento no salen de comparar una etiqueta: usa la clave del núcleo (status.tone, TrainingState o rangeTone).",
    mal: `const warn = screen.status?.label === "Sobrecarga"`,
    bien: `const warn = screen.status?.tone === "CAUTION"`,
  },
  {
    id: "grafica-sin-nombre",
    origen: "UX-R07-006: el lector de pantalla no oía nada de ninguna gráfica, en ninguna de las tres plataformas",
    archivos: /^web\/src\/.*\.tsx$/,
    patron: /<svg[^>]*className=["'`](?:[^"'`]*\s)?(?:trend|spark)[^>]*aria-hidden/,
    mensaje: "Una gráfica lleva role=\"img\" y aria-label con el resumen del núcleo (chartView(...).summary), no aria-hidden.",
    mal: `<svg className="trend" aria-hidden="true">`,
    bien: `<svg className="trend" role="img" aria-label={view.summary}>`,
  },
  {
    id: "formato-a-mano",
    origen: "Decisión 6 de Gabriel (2026-12-09, R8 P12 y R7 P9): «6146 pasos · 12 500 pasos · 6 h 51 min» (RAE) en una sola tabla del núcleo; había «55′», «6,8 h» junto a «6 h 51», «6.146» junto a «6146» y «KG»",
    archivos: INTERFAZ,
    // Primas de minutos y segundos en un texto (también escritas ′ y ″), horas con decimales, miles con punto y «KG»
    patron: /["'`>][^"'`<\n]*(?:[′″]|\\u203[23])|%\.\d+f ?h\b|chunked\(3\)\.joinToString\("\."\)|toLocaleString\(|["'`>][^"'`<\n]*\b[1-9]\d{0,2}\.\d{3}(?![\d.])|["'`>][^"'`<\n]*\b(?:KG|Kg)\b/,
    soloTexto: true,
    mensaje: "Formato escrito a mano. Usa Formats.kt del núcleo: integerText/numberText (6146, 12 500), sleepText/hoursMinutes (6 h 51 min), minutesText/secondsText (4 min, 30 s), zoneMinutesText, y valueText/rangeText de Metric; «kg» en minúscula.",
    mal: `Text("\\(activity.minutes)′")`, bien: `Text("\\(activity.minutes) min")`,
    otros: [
      ["iosApp/iosApp/X.swift", `Text(String(format: "%.1f h", hours))`, `Text(metric.valueText)`],
      ["shared/src/commonMain/X.kt", `private fun thousands(n: Int) = n.toString().reversed().chunked(3).joinToString(".").reversed()`, `value = integerText(steps)`],
      ["shared/src/commonMain/X.kt", `B("principal", 1.75, "Z4", detail = "8\\u201312\\u00d7100 a CSS, desc. 10\\u201315\\u2033")`, `B("principal", 1.75, "Z4", detail = "8\\u201312\\u00d7100 a CSS, desc. 10\\u201315 s")`],
      ["shared/src/commonMain/X.kt", `Triple(1000.0, 8, "Mes de 1.000")`, `Triple(1000.0, 8, "Mes de 1000")`],
      ["web/src/X.tsx", `<th>{e.timed ? "Peso" : "Kg"}</th>`, `<th>{e.timed ? "Peso" : "kg"}</th>`],
      ["web/src/X.tsx", `<p>Subes 5 KG al mes.</p>`, `<p>Subes 5 kg al mes.</p>`],
    ],
  },
  {
    id: "unidad-que-se-parte",
    origen: "Auditoría del detalle de actividad (R7 AC-706, R8 AC-010; tanda AC-2, 2026-12-16): «38,47 / km» se partía al final de la línea porque la cifra y su unidad iban con espacio normal; la tabla de formatos tiene unitText (espacio que no se parte)",
    archivos: /^shared\/src\/commonMain\/kotlin\/app\/brivel\/app\/.*\.kt$/, excepto: /\/Formats\.kt$/,  // el motor (engine/) tiene sus goldens: aparte
    // Una cifra interpolada seguida de un espacio normal y de km, km/h, /km, ppm, W o /100 m dentro de un texto
    patron: /["'`][^"'`\n]*\} (?:\/?km(?:\/h)?|ppm|W|\/100 m)\b/,
    soloTexto: true,
    mensaje: "Cifra y unidad con espacio normal: se separan al cambiar de línea. Usa unitText(valor, \"km\") de Formats.kt (espacio que no se parte), como el resto de formatos de la tabla.",
    mal: `Stat("Distancia", "${"$"}{fmt(d)} km")`, bien: `Stat("Distancia", unitText(fmt(d), "km"))`,
    // Trinquete: lo que aún no se ha pasado a unitText (material, hitos, previsión de Hoy); que no crezca
    tope: { "shared/src/commonMain/kotlin/app/brivel/app/Gear.kt": 3, "shared/src/commonMain/kotlin/app/brivel/app/Milestones.kt": 6, "shared/src/commonMain/kotlin/app/brivel/app/Screens.kt": 1 },
  },
  {
    id: "error-en-llano",
    origen: "Auditoría UX R3c P8 (UX-R03c-002, UX-R08-007; tanda T6, 2026-12-10): el mismo fallo de red se leía de ocho maneras, y en la web llegaba en inglés («Failed to fetch»). Una sola traducción, syncErrorText en SyncErrors.kt del núcleo",
    archivos: INTERFAZ, excepto: /^shared\/src\/commonMain\//,  // el núcleo es quien traduce
    // Textos de error de red escritos a mano (o el del navegador o el sistema), y mirar el código HTTP en la pantalla
    patron: /["'`>][^"'`<\n]*(?:Failed to fetch|NetworkError|Falta el token de sincronización|Demasiadas (?:peticiones|subidas|altas)|Sin conexión\. Tus datos|ya no está unido a tu copia|Muchos intentos seguidos|El servidor no responde ahora)|No se pudo (?:sincronizar|conectar|enviar|importar|guardar|completar|abrir|leer|descifrar)|Relleno no válido|no devolvió wellness|respondió \$\{|\b(?:UnknownHostException|SocketTimeoutException|NSURLErrorNotConnectedToInternet)\b|\b(?:e|err|error|ex)\.status\s*[=!]==?\s*(?:401|429|5\d\d)\b/,
    soloTexto: true,
    mensaje: "Texto de error escrito a mano («No se pudo…» sin qué hacer, el de red, «Relleno no válido», «wellness»…), o el código HTTP mirado en la pantalla. Un error es «No se ha podido {acción}. {Qué hacer}.» y vive en el núcleo (ErrorTexts.kt: userMessage, FailedAction, UNEXPECTED_TEXT; en la web, core.errorText(e, acción)). La traducción vive en el núcleo (shared/.../sync/SyncErrors.kt: syncErrorText, SYNC_OFFLINE, SYNC_UNLINKED…); la SyncException ya trae el texto en llano: píntalo tal cual, y para el 401 usa isSyncUnlinked + SYNC_REJOIN_ACTION.",
    mal: `onDone("Failed to fetch")`, bien: `onDone(errorText(e), rejoinAction(core, e))`,
    otros: [
      ["web/src/X.tsx", `e instanceof Error && e.message ? e.message : "No se pudo sincronizar"`, `core.errorText(e, "sync")`],
      ["androidApp/src/main/X.kt", `val why = e.message ?: "No se pudo importar"`, `val why = userMessage(e, FailedAction.IMPORT)`],
      ["androidApp/src/main/X.kt", `act.show("Falta el token de sincronización o no es válido")`, `act.show(e.message)`],
      ["iosApp/iosApp/X.swift", `Text("Sin conexión. Tus datos siguen aquí; prueba más tarde")`, `Text(error.localizedDescription)`],
      ["web/src/X.tsx", `if (e.status === 429) setMessage("Espera un minuto")`, `setMessage(errorText(e))`],
    ],
  },
  {
    id: "nombre-borrar-datos",
    origen: "«Borrar todo» en las apps y «Borrar mis datos» en el pie de la web: Gabriel decidió un nombre y un sitio, Ajustes → Tus datos (2026-12-09, decisión 8, R3c P6)",
    archivos: INTERFAZ,
    patron: /^.*?(?:["'`]|(?<![-=])>)[^"'`<>/\n]*\bBorrar todo\b/,
    soloTexto: true,
    mensaje: "La acción se llama «Borrar mis datos» y su confirmación «¿Borrar todos tus datos?», en Ajustes → Tus datos de las tres.",
    mal: `SettingsRow("Borrar todo", color = Palette.danger) { confirmDelete = true }`,
    bien: `SettingsRow("Borrar mis datos", color = Palette.danger) { confirmDelete = true }`,
  },
  {
    id: "accion-sin-fijar",
    origen: "Auditoría del 2026-12-02: una etiqueta (@v7) la puede mover quien controla la acción y el CI firma el apk",
    archivos: /^\.github\/workflows\/.*\.ya?ml$/,
    patron: /uses:\s*[\w.\/-]+@(?![0-9a-f]{40}\b)/,
    mensaje: "Acción de GitHub sin fijar por SHA. Pon el commit completo y la versión en un comentario (gh api repos/<dueño>/<acción>/git/ref/tags/<versión>); Dependabot lo mantiene al día.",
    mal: `      - uses: actions/checkout@v7`, bien: `      - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1  # v7`,
  },
  // Movimiento (T8.3; R4 §P-07, UX-R04-011): tiempos solo de los tokens y «reducir movimiento» leído en un solo sitio
  {
    id: "movimiento-suelto-css",
    origen: "Auditoría UX del 2026-12-03 (UX-R04-011, R4 §P-07): tres transiciones con tiempos a mano y «reducir movimiento» solo en la flecha de un pliegue (T8.3)",
    archivos: /^web\/src\/.*\.css$/,
    patron: /\b(transition|animation)(-duration)?:[^;{}]*(?<![\w.-])\d*\.?\d+m?s\b/,
    mensaje: "Un tiempo de animación escrito a mano. Usa var(--motion-press|short|medium|countdown) de :root, que «reducir movimiento» pone a 0.",
    mal: `.chev { transition: transform .15s; }`, bien: `.chev { transition: transform var(--motion-short) var(--motion-ease); }`,
  },
  {
    id: "movimiento-propio-web",
    origen: "R4 §P-07: «reducir movimiento» se lee en UN solo sitio por plataforma (T8.3)",
    archivos: /^web\/src\/.*\.tsx?$/, excepto: /\/movimiento\.ts$/,
    patron: /startViewTransition\(|prefers-reduced-motion|\.animate\(/,
    mensaje: "Animación o lectura de «reducir movimiento» fuera de web/src/movimiento.ts. Pasa por conTransicion() (que respeta el ajuste) o por un token --motion-* en CSS.",
    mal: `document.startViewTransition(() => setOpen(true))`, bien: `conTransicion(de, a, () => setOpen(true))`,
  },
  {
    id: "movimiento-suelto-android",
    origen: "R4 §P-07 (T8.3): los tiempos y las transiciones propias viven en Motion.kt; el ajuste se lee en reduceMotion()",
    archivos: /^androidApp\/src\/main\/.*\.kt$/, excepto: /\/Motion\.kt$/,
    patron: /\b(AnimatedContent|AnimatedVisibility|Crossfade|animate\w*AsState|animateContentSize|tween|areAnimatorsEnabled)\(/,
    mensaje: "Animación propia fuera de Motion.kt. Usa Motion.SHORT|MEDIUM y reduceMotion() allí, o la transición del sistema (hojas, snackbar). Con «reducir movimiento» no debe moverse nada.",
    mal: `AnimatedVisibility(visible) { Text("hola") }`, bien: `Screens(place) { shown -> … }`,
  },
  {
    id: "movimiento-suelto-ios",
    origen: "R4 §P-07 (T8.3): la animación propia usa el enum Motion (Components.swift), que respeta «reducir movimiento»; el empuje es el del sistema",
    archivos: /^iosApp\/iosApp\/.*\.swift$/, excepto: /\/Components\.swift$/,
    patron: /withAnimation\s*\{|withAnimation\(\.|\.animation\(\.|\.transition\(|isReduceMotionEnabled/,
    mensaje: "Animación a mano, sin pasar por Motion. Usa withAnimation(Motion.short|medium) o .animation(Motion.press, value:); empujes y hojas, los del sistema (NavigationStack, sheet).",
    mal: `Button("Abrir") { withAnimation { open.toggle() } }`, bien: `Button("Abrir") { withAnimation(Motion.short) { open.toggle() } }`,
  },
  // Voz y textos (T7.1; docs/DISENO_PULSO.md, «Voz y textos»; R8 §P1): la guía, hecha reglas. Las del entreno libre y las
  // unidades ya están en `nombre-entreno-libre` y `formato-a-mano`.
  {
    id: "texto-rango-variante",
    origen: "Auditoría UX del 2026-12-03 (UX-R08-005, R8 §P4): «rango habitual», «rango normal» y «lo normal en ti» para lo mismo; el nombre es «Tu rango» (T7.1)",
    archivos: INTERFAZ,
    patron: enTexto("rango (habitual|normal)|lo normal en ti"), soloTexto: true,
    mensaje: "Variante de «tu rango». Un solo nombre en las tres: «tu rango» («Dentro de tu rango (6823–11 117)»).",
    mal: `"Dentro de tu rango habitual (6823–11 117)"`, bien: `"Dentro de tu rango (6823–11 117)"`,
  },
  {
    id: "texto-sigla-sola",
    origen: "Auditoría UX del 2026-12-03 (UX-R08-009, R8 §P6): «no entiendo como traducen los acrónimos… solo produce confusión» (reseña de TrainingPeaks); la versión llana va delante y la sigla al tocar (T7.1)",
    archivos: INTERFAZ, excepto: /\/(engine|intervals)\//,
    // Las carpetas engine/ e intervals/ hablan con intervals.icu (RPE, FTP en sus códigos) y no se ven. En un texto, una sigla de la lista de «Siglas» sin su versión llana en la misma línea; «en siglas» es el glosario
    patron: /^(?!.*[Ee]n siglas)(?:(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])(?:VFC|HRV)\b)(?!.*[Vv]ariabilidad del pulso)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])VO2max\b)(?!.*[Cc]apacidad aeróbica|.*oxígeno máximo)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])FC\b)(?!.*[Pp]ulso)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])FTP\b)(?!.*[Pp]otencia umbral)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])CSS\b)(?!.*umbral en el agua)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])LTHR\b)(?!.*[Pp]ulso umbral)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])RPE\b)(?!.*[Ee]sfuerzo)|(?=.*(?:["'`]|>(?=[^\s,=(]))[^"'`<\n]*(?<![-\w])(?:ATL|CTL|TSB)\b)(?!.*(?:[Ff]atiga|[Cc]arga acumulada|[Ff]rescura)))/,
    soloTexto: true,
    mensaje: "Sigla sin su versión llana en el mismo texto. Di primero lo llano (variabilidad del pulso, capacidad aeróbica, pulso, potencia umbral, ritmo umbral en el agua, esfuerzo, fatiga, carga acumulada, frescura) y deja la sigla para la explicación al tocar (GLOSSARY).",
    mal: `Text("FC en reposo")`, bien: `Text("Pulso en reposo")`,
    otros: [["web/src/X.tsx", `<p>Tu FTP sube con cada test.</p>`, `<p>Tu potencia umbral (FTP) sube con cada test.</p>`]],
  },
  {
    id: "texto-toca-boton",
    origen: "Auditoría UX del 2026-12-03 (R8 §P1, regla 11): «Toca «Guardar»» no vale para ratón ni teclado; «Pulsa» sí. «Toca» solo es «te toca» (T7.1)",
    archivos: INTERFAZ,
    patron: enTexto("\\b[Tt]oca (?:el |la |los |las |en |un ejercicio|una fila|«|\\\\?\")"), soloTexto: true,
    mensaje: "«Toca» para pulsar: usa «Pulsa» (vale para dedo, ratón y teclado). «Toca» solo en el sentido de «te toca» («Hoy toca»).",
    mal: `Text("Toca «Guardar» para terminar.")`, bien: `Text("Pulsa «Guardar» para terminar.")`,
  },
  {
    id: "verbo-retirado",
    origen: "docs/DISENO_PULSO.md, tabla de verbos; revisión del 2026-12-30: «Subir actividad», «Crear mi rutina» y «Hacer «X» hoy» seguían en pantalla",
    archivos: INTERFAZ,
    patron: /[Ss]ubir (?:actividad|FIT)|Crear mi rutina|(?:Hacer|Empezar) «[^»]*» hoy|[Dd]esvincul|[Vv]inculas /, soloTexto: true,
    mensaje: "Verbo retirado: «Importar actividad», «Nueva rutina», «Empezar «X»», «Conectar» y «Desconectar» (docs/DISENO_PULSO.md, tabla de verbos).",
    mal: `<button onClick={abrir}>Subir actividad</button>`, bien: `<button onClick={abrir}>Importar actividad</button>`,
  },
  {
    id: "texto-vale",
    origen: "Auditoría UX del 2026-12-03 (R8 §P2 y §P1, regla 7): «Vale», «Aceptar» y «Sí» como botón no dicen qué se hace; el botón lleva el verbo de la acción («Borrar», «Cerrar»). El selector de fecha de Android pone el suyo (T7.1)",
    archivos: INTERFAZ, salvo: /control nativo/,
    patron: /["'`>]\s*(?:Vale|Aceptar|Sí)\s*["'`<]/, soloTexto: true,
    mensaje: "Botón «Vale», «Aceptar» o «Sí». Usa el verbo de la acción («Borrar», «Cerrar», «Guardar»). Si es un control nativo que no se puede cambiar, dilo en la línea: // control nativo: <cuál>.",
    mal: `<button onClick={close}>Vale</button>`, bien: `<button onClick={close}>Cerrar</button>`,
    otros: [["androidApp/src/main/X.kt", `}) { Text("Aceptar") } },`, `}) { Text("Aceptar") } },  // control nativo: el selector de fecha de Android`]],
  },
  {
    id: "texto-etiqueta-como-clave",
    origen: "Auditoría UX del 2026-12-03 (R8 §P5, UX-R08-010): cada plataforma decidía el color de «Sobrecarga» y «Perdiendo forma» comparando el texto; si cambia el nombre, deja de pintarse bien. Lo decide el núcleo (T7.1)",
    archivos: /^(web\/src|androidApp\/src\/main|iosApp\/iosApp)\/.*\.(tsx?|kt|swift)$/,
    patron: /\blabel ===? "/,
    mensaje: "Una decisión tomada comparando el texto que se ve. El texto puede cambiar: que el núcleo mande un campo propio (un enum o un booleano, p. ej. StatusView.warn) y la pantalla lo lea.",
    mal: `const warn = screen.status?.label === "Sobrecarga"`, bien: `const warn = screen.status?.warn`,
    otros: [["androidApp/src/main/X.kt", `val warn = st.label == "Sobrecarga"`, `val warn = st.warn`]],
  },
]

// Reglas sobre qué archivos hay en el repo, no sobre sus líneas
const REGLAS_REPO = [
  {
    id: "cuentas-sin-politica-v8",
    origen: "«La rama del ciclo 12 creo que era con los inicios de sesión de Google y Apple, a la espera de Apple» (2026-11-26): casi se fusiona",
    falla: (rutas) => rutas.includes("server/src/cuentas.ts") && rutas.includes("docs/legal/CAMBIOS_POLITICA_V8.md"),
    mensaje: "Entrar con Google o Apple (server/src/cuentas.ts) no puede llegar a master con la política v8 en borrador (docs/legal/CAMBIOS_POLITICA_V8.md) ni sin la cuenta de Apple Developer. Publica la v8 y retira el borrador, o deja ciclo-12 sin fusionar.",
    mal: ["server/src/cuentas.ts", "docs/legal/CAMBIOS_POLITICA_V8.md"], bien: ["server/src/cuentas.ts", "docs/legal/POLITICA_PRIVACIDAD.md"],
  },
]
// Reglas sobre un archivo entero: algo que debe estar si hay otra cosa (no se ve línea a línea)
const REGLAS_ARCHIVO = [
  {
    id: "web-fuera-del-worker",
    origen: "2026-12-30: /assets/* pasó por el Worker para arreglar un 404. Gastaba el cupo diario de peticiones y, agotado, Cloudflare dejaba de servir la web entera",
    archivos: /^server\/wrangler\.jsonc$/,
    falla: (texto) => !/"run_worker_first": \["\/api\/\*"\]/.test(texto),
    mensaje: "Por el Worker solo pasa /api/*: lo demás son archivos, que Cloudflare sirve sin límite aunque la API caiga. Las direcciones de la web van en web/public/_redirects.",
    mal: `"run_worker_first": ["/api/*", "/assets/*"]`, bien: `"run_worker_first": ["/api/*"]`,
  },
  {
    id: "modo-sin-backhandler",
    origen: "El atrás del sistema en el modo «Ordenar» salía de la app (UX-R10a-010, auditoría UX 2026-12-03); «Editar Hoy» lo cierra con BackHandler (d2, 2026-12-16)",
    archivos: /^androidApp\/src\/main\/.*\.kt$/,
    falla: (texto) => /\bvar (editing|reordering|selecting) by rememberSaveable \{ mutableStateOf\(false\)/.test(texto) && !/\bBackHandler\(/.test(texto),
    mensaje: "Un modo que se abre y se cierra (editing, reordering, selecting) sin BackHandler: el atrás del sistema saldría de la app. Añade BackHandler(modo) { modo = false } (androidx.activity.compose).",
    mal: `var editing by rememberSaveable { mutableStateOf(false) }`, bien: `var editing by rememberSaveable { mutableStateOf(false) }\nBackHandler(editing) { editing = false }`,
  },
  {
    id: "reducir-movimiento",
    origen: "R4 §P-07 (UX-R04-011, UX-R09-020): un token de movimiento sin su valor en `prefers-reduced-motion` sigue moviéndose para quien lo pidió (T8.3)",
    archivos: /^web\/src\/styles\.css$/,
    falla: (texto) => {
      const bloque = /@media \(prefers-reduced-motion: reduce\) \{([^@]*?)\n\}/.exec(texto)?.[1] ?? ""
      return [...texto.matchAll(/(--motion-(?!ease)[\w-]+):\s*[^;]*;/g)].some(([, token]) => !new RegExp(`${token}:\\s*0s`).test(bloque))
    },
    mensaje: "Un --motion-* sin su 0s dentro de @media (prefers-reduced-motion: reduce) en styles.css. Todos se redefinen allí, y --press-scale a 1.",
    mal: ":root { --motion-short: 200ms; }", bien: ":root { --motion-short: 200ms; }\n@media (prefers-reduced-motion: reduce) {\n  :root { --motion-short: 0s; }\n}",
  },
  {
    id: "estilo-de-boton-sin-zona-de-toque-ios",
    origen: "Nicklas, tester, 2026-12-22 (vídeo): «Responder 3 preguntas» se iluminaba al tocarlo por un lado, pero no hacía nada. Ningún ButtonStyle decía qué zona se puede tocar, y el cristal de iOS 26 no la da",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    // De cada estilo, su cuerpo: desde su declaración hasta la llave que cierra en la primera columna
    falla: (texto) => [...texto.matchAll(/^(?:private )?struct \w+: (?:Primitive)?ButtonStyle \{[\s\S]*?^\}/gm)].some(([estilo]) => !estilo.includes(".contentShape(")),
    mensaje: "Un ButtonStyle sin .contentShape(TouchArea()): el botón se ve entero, pero solo responde sobre su texto. Añádelo al final de la etiqueta en makeBody.",
    mal: "struct A: ButtonStyle {\n    func makeBody(configuration: Configuration) -> some View { configuration.label.glass(c, in: Capsule()) }\n}",
    bien: "struct A: ButtonStyle {\n    func makeBody(configuration: Configuration) -> some View { configuration.label.glass(c, in: Capsule()).contentShape(TouchArea()) }\n}",
  },
  {
    id: "boton-sin-estilo-ios",
    origen: "Gabriel, 2026-12-30: «que la regla revise todos los botones»",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    donde: botonesSinEstiloIos,
    mensaje: "Un botón sin estilo de la casa. Ponle PrimaryStyle, SecondaryStyle, RowStyle o TextActionStyle, a él o a lo que lo contiene. En barras, diálogos y menús lo pone el sistema.",
    mal: `HStack { Button("Retirar") { quitar() } }`,
    bien: `HStack { Button("Retirar") { quitar() } }.buttonStyle(TextActionStyle())\n.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } } }`,
  },
  {
    id: "accion-de-pantalla-como-enlace-ios",
    origen: "Gabriel, 2026-12-30: «el icono de cerrar en entrenar sin rutina no tiene estilo, es una etiqueta a» y «que la regla revise todos los botones». Había 15 más: Cancelar, Listo y Cerrar",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    donde: accionesComoEnlaceIos,
    mensaje: "Cerrar, cancelar, guardar o terminar es un botón, no un enlace subrayado: PrimaryStyle o SecondaryStyle (compact: true en una cabecera).",
    mal: `Button("Cancelar") {\n  cerrar()\n}.buttonStyle(TextActionStyle())`, bien: `Button("Cancelar") {\n  cerrar()\n}.buttonStyle(SecondaryStyle())`,
  },
  {
    id: "accion-de-pantalla-como-enlace-web",
    origen: "Gabriel, 2026-12-30: «el icono de cerrar en entrenar sin rutina no tiene estilo, es una etiqueta a» y «que la regla revise todos los botones». Había 15 más: Cancelar, Listo y Cerrar",
    archivos: /^web\/src\/.*\.tsx$/,
    donde: (texto) => botonesWeb(texto).filter((b) => /className="(text|link)\b/.test(b.abre) && ACCION_DE_PANTALLA.test(b.texto)).map((b) => lineaDe(texto, b.en)),
    mensaje: "Cerrar, cancelar, guardar o terminar es un botón, no un enlace subrayado: className=\"primary\" o \"secondary\".",
    mal: `<button className="text"\n  onClick={() => close()}>Listo</button>`, bien: `<button className="primary"\n  onClick={() => close()}>Listo</button>`,
  },
  {
    id: "boton-sin-clase-web",
    origen: "Gabriel, 2026-12-30: «que la regla revise todos los botones»",
    archivos: /^web\/src\/.*\.tsx$/,
    donde: (texto) => botonesWeb(texto).filter((b) => !b.abre.includes("className=")).map((b) => lineaDe(texto, b.en)),
    mensaje: "Un botón sin clase sale como lo pinte el navegador o lo que lo contiene. Ponle primary, secondary, text o la suya.",
    mal: `<button onClick={() => pick()}>Medio</button>`, bien: `<button role="menuitem"\n  className="menu-item" onClick={() => pick()}>Medio</button>`,
  },
  {
    id: "accion-subrayada-web",
    origen: "Gabriel, 2026-12-30: «sigue habiendo botones con etiquetas a directamente, como Editar, Quiero un plan de Brivel y Añadir a Hoy». La regla de antes solo miraba cerrar, cancelar y guardar",
    archivos: /^web\/src\/.*\.css$/,
    donde: (css) => [...css.matchAll(/([^{}]*)\{([^{}]*)\}/g)].filter(([, selector, cuerpo]) => /text-decoration(-line)?: underline/.test(cuerpo) && !/(^|[\s,>])a\b/.test(selector.replace(/\/\*[\s\S]*?\*\//g, "")))
      .map((m) => lineaDe(css, m.index + m[0].indexOf("{"))),
    mensaje: "Subrayado, solo los enlaces (a). Un botón parece un botón: primary, secondary o text (cápsula pequeña).",
    mal: "button.text { text-decoration: underline; }", bien: ".legal a { text-decoration: underline; }",
  },
  {
    id: "barra-que-corta-ios",
    origen: "Gabriel, 2026-12-29 y 30: «los menús superiores e inferiores tienen un margen del color del fondo». Se quitó de la sesión de fuerza y siguió en la pantalla de elegir plan, donde los botones iban fuera del ScrollView",
    archivos: /^iosApp\/iosApp\/.*\.swift$/,
    donde: barrasQueCortanIos,
    mensaje: "Una barra fija que corta lo que se desliza. Lo que va fijo, en .safeAreaInset(edge:) del ScrollView, nunca a su lado en un VStack: sin fondo si solo lleva botones, con .fadingBar(.top) o .fadingBar(.bottom) si lleva texto.",
    mal: `VStack { cabecera\n ScrollView { lista }\n Button("Siguiente") {} }`,
    bien: `ScrollView { lista }.safeAreaInset(edge: .bottom) { Button("Siguiente") {} }`,
  },
  {
    id: "barra-que-corta-web",
    origen: "Gabriel, 2026-12-29: lo mismo en la web (editar rutina, elegir ejercicios y la sesión de fuerza)",
    archivos: /^web\/src\/.*\.css$/,
    donde: barrasQueCortanWeb,
    mensaje: "Una barra pegada a un borde con el color del fondo corta lo que se desliza. Quítale el fondo y pon pointer-events: none (y auto en sus hijos).",
    mal: ".barra { position: sticky; bottom: 0; background: var(--bg); }", bien: ".barra { position: sticky; bottom: 0; pointer-events: none; }",
  },
  {
    id: "permiso-de-salud-sin-justificar",
    origen: "Play Console paró la versión 368 el 2026-12-23: al subir el AAB pidió una justificación escrita por cada android.permission.health.* del manifiesto (13 campos), y hubo que redactarlas con la versión ya bloqueada",
    archivos: /^androidApp\/src\/main\/AndroidManifest\.xml$/,
    falla: (texto) => sinJustificar(texto).length > 0,
    mensaje: `Un permiso de salud o de servicio en primer plano que no está en ${PERMISOS_DOC}: Google Play no publicará la versión hasta que tenga su justificación escrita. Añade su fila allí, diciendo qué función concreta de la app usa el dato, y de ahí se copia a Play Console.`,
    mal: `<uses-permission android:name="android.permission.health.READ_BLOOD_PRESSURE" />`,
    bien: `<uses-permission android:name="android.permission.health.READ_SLEEP" />`,
  },
]
for (const r of REGLAS_ARCHIVO) r.falla ??= (texto) => r.donde(texto).length > 0  // con `donde`, las líneas salen en el mensaje
const revisarArchivo = (ruta, texto) => REGLAS_ARCHIVO.filter((r) => r.archivos.test(ruta) && r.falla(texto)).map((r) => `${ruta}${r.donde ? ":" + r.donde(texto).join(", ") : ""}: [${r.id}] ${r.mensaje}\n    Origen: ${r.origen}`)
const revisarRepo = (rutas) => REGLAS_REPO.filter((r) => r.falla(rutas)).map((r) => `[${r.id}] ${r.mensaje}\n    Origen: ${r.origen}`)

function revisar(regla, ruta, texto) {
  if (!regla.archivos.test(ruta) || regla.excepto?.test(ruta)) return []
  const comentario = (linea) => regla.soloTexto && /^\s*(\/\/|\/?\*)/.test(linea)  // los textos vetados, solo en lo que ve el usuario
  return texto.split("\n").flatMap((linea, i) => regla.patron.test(linea) && !comentario(linea) && !regla.salvo?.test(linea) ? [`${ruta}:${i + 1}: [${regla.id}] ${regla.mensaje}\n    ${linea.trim().slice(0, 140)}\n    Origen: ${regla.origen}`] : [])
}

/** Con `tope` (trinquete): un archivo puede tener hasta su tope de líneas que incumplen, ni una más; si tiene menos, hay
 *  que bajar el tope, para que lo arreglado no vuelva. Sin tope, cero. */
function revisarConTope(regla, ruta, texto) {
  const hallados = revisar(regla, ruta, texto)
  const tope = regla.tope?.[ruta] ?? 0
  if (hallados.length > tope) return tope ? [`${ruta}: [${regla.id}] ${hallados.length} líneas incumplen y su tope es ${tope}: lo nuevo, con la escala.`, ...hallados] : hallados
  if (hallados.length < tope) return [`${ruta}: [${regla.id}] trinquete: quedan ${hallados.length} y su tope es ${tope}. Baja el tope en scripts/reglas.mjs a ${hallados.length}.`]
  return []
}

if (process.argv.includes("--probar")) {
  let mal = 0
  const prueba = { patron: /x/, archivos: /^a$/, tope: { a: 1 }, id: "trinquete" }
  if (revisarConTope(prueba, "a", "x").length !== 0 || revisarConTope(prueba, "a", "x\nx").length !== 3 || revisarConTope(prueba, "a", "").length !== 1) {
    console.error("✗ el trinquete (tope) no cuenta bien"); mal++
  }
  for (const r of REGLAS) {
    const ruta = r.ruta ?? { "unidad-que-se-parte": "shared/src/commonMain/kotlin/app/brivel/app/X.kt", "color-suelto-android": "androidApp/src/main/X.kt", "hoja-sin-sheet": "androidApp/src/main/X.kt", "toque-vacio-android": "androidApp/src/main/X.kt", "clic-sin-boton-android": "androidApp/src/main/X.kt", "estado-sin-guardar-android": "androidApp/src/main/X.kt", "hoja-sin-proteccion-android": "androidApp/src/main/X.kt", "aviso-fuera-de-notice-android": "androidApp/src/main/X.kt", "color-suelto-ios": "iosApp/iosApp/X.swift", "boton-plain-ios": "iosApp/iosApp/X.swift", "accion-subrayada": "iosApp/iosApp/X.swift", "accion-sin-capsula-android": "androidApp/src/main/X.kt", "boton-de-material-android": "androidApp/src/main/X.kt", "accion-de-pantalla-como-enlace-android": "androidApp/src/main/X.kt", "ios-red-sin-runasync": "iosApp/iosApp/X.swift", "ios-cancelar-sin-preguntar": "iosApp/iosApp/X.swift", "accion-sin-fijar": ".github/workflows/x.yml", "puerto-fijo-de-pruebas": "web/playwright.config.ts", "ios-exito-en-alerta": "iosApp/iosApp/X.swift", "movimiento-suelto-android": "androidApp/src/main/X.kt", "movimiento-suelto-ios": "iosApp/iosApp/X.swift", "letra-suelta-android": "androidApp/src/main/X.kt", "letra-suelta-ios": "iosApp/iosApp/X.swift", "radio-suelto": "androidApp/src/main/X.kt", "espacio-suelto": "androidApp/src/main/X.kt" }[r.id]
      ?? (r.archivos.test("web/src/x.css") ? "web/src/x.css" : r.archivos.test("web/src/X.tsx") ? "web/src/X.tsx" : "shared/src/commonMain/X.kt")
    if (revisar(r, ruta, r.mal).length !== 1) { console.error(`✗ ${r.id} no caza su ejemplo malo: ${r.mal}`); mal++ }
    if (revisar(r, ruta, r.bien).length !== 0) { console.error(`✗ ${r.id} se queja del ejemplo bueno: ${r.bien}`); mal++ }
    for (const [otra, m, b] of r.otros ?? []) {
      if (revisar(r, otra, m).length !== 1) { console.error(`✗ ${r.id} no caza su ejemplo malo: ${m}`); mal++ }
      if (revisar(r, otra, b).length !== 0) { console.error(`✗ ${r.id} se queja del ejemplo bueno: ${b}`); mal++ }
    }
  }
  for (const r of REGLAS_ARCHIVO) {
    if (!r.falla(r.mal)) { console.error(`✗ ${r.id} no caza su ejemplo malo`); mal++ }
    if (r.falla(r.bien)) { console.error(`✗ ${r.id} se queja del ejemplo bueno`); mal++ }
  }
  for (const r of REGLAS_REPO) {
    if (!r.falla(r.mal)) { console.error(`✗ ${r.id} no caza su ejemplo malo`); mal++ }
    if (r.falla(r.bien)) { console.error(`✗ ${r.id} se queja del ejemplo bueno`); mal++ }
  }
  console.log(mal ? `${mal} reglas mal hechas` : `${REGLAS.length + REGLAS_ARCHIVO.length + REGLAS_REPO.length} reglas probadas`)
  process.exit(mal ? 1 : 0)
}

const archivos = execFileSync("git", ["ls-files"], { encoding: "utf8" }).split("\n").filter(Boolean)
const fallos = archivos.flatMap((ruta) => {
  const reglas = REGLAS.filter((r) => r.archivos.test(ruta) && !r.excepto?.test(ruta))
  return reglas.length ? reglas.flatMap((r) => revisarConTope(r, ruta, readFileSync(ruta, "utf8"))) : []
}).concat(archivos.flatMap((ruta) => REGLAS_ARCHIVO.some((r) => r.archivos.test(ruta)) ? revisarArchivo(ruta, readFileSync(ruta, "utf8")) : []), revisarRepo(archivos))
console.log(fallos.length ? fallos.join("\n\n") + `\n\n${fallos.length} incumplimientos de las reglas de Brivel` : `Reglas de Brivel: ${REGLAS.length + REGLAS_ARCHIVO.length + REGLAS_REPO.length} reglas, todo en orden`)
process.exit(fallos.length ? 1 : 0)
