import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"
import { llenar } from "./llenar"
import { ANTES, DESPUES, HOJAS, type Pantalla } from "./mapa"

// Lo que aparece al pulsar algo sale pegado a lo que se ha pulsado: dentro de su tarjeta o justo debajo, no detrás de otras
// cosas que ya estaban. Nació de «Preparar una carrera», cuyo formulario salía tres tarjetas más abajo (Gabriel, 2026-12-31:
// «no es la primera vez que tengo que decírtelo»). Las demás pruebas miran cada pantalla recién abierta y no lo veían.
// Pulsa cada control de cada pantalla del mapa, uno a uno, partiendo siempre de la pantalla recién abierta.
const FUERA = /^(Exportar|Importar|Elegir archivo|Guardar una copia|Ir a Garmin|Conectar con|Enviar|Borrar mis datos|Terminar y guardar|Serie hecha|Saltar)/
const CONTROLES = "main button, main summary, main input[type=checkbox], dialog[open] button, dialog[open] summary, dialog[open] input[type=checkbox]"

/** Pulsa los controles `camino` uno tras otro y dice qué ha aparecido lejos del último; `mas`: cuántos controles nuevos deja ver. */
const pulsar = (page: Page, camino: number[]) => page.evaluate(async ({ camino, controles, fuera }) => {
  const visible = (e: Element) => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && !e.closest("[aria-hidden=true], .sr-only, .notice") }
  const capaActual = () => document.querySelector("dialog[open]") ?? document.querySelector("main") ?? document.body
  const lista = (capa: Element) => [...document.querySelectorAll<HTMLElement>(controles)].filter((e) => capa.contains(e) && visible(e))
  // Lo que se ve: textos y campos. Lo que flota encima (un menú) no «aparece debajo»
  const flota = (x: Element) => { for (let p: Element | null = x; p; p = p.parentElement) if (["fixed", "absolute"].includes(getComputedStyle(p).position)) return true; return false }
  const hojas = (raiz: Element) => [...raiz.querySelectorAll("*")].filter((x) => visible(x) && ([...x.childNodes].some((c) => c.nodeType === 3 && c.textContent!.trim()) || x.matches("input, select, textarea")))
  const nada = { fallo: null as string | null, mas: 0, fin: false }
  for (const [i, n] of camino.entries()) {
    const capa = capaActual()
    const controlesAntes = lista(capa)
    const e = i === 0 ? controlesAntes[n] : (window as any).nuevos?.[n] as HTMLElement
    if (!e) return { ...nada, fin: true }
    const nombre = (e.getAttribute("aria-label") ?? e.closest("label")?.textContent ?? e.textContent ?? "").trim().replace(/\s+/g, " ").slice(0, 50)
    if ((e as HTMLButtonElement).disabled || new RegExp(fuera).test(nombre)) return nada
    const antes = hojas(capa)
    const estaban = new Set(antes)
    const ruta = location.pathname
    e.click()
    await new Promise((r) => setTimeout(r, 60))
    // Otra pantalla, una hoja, o lo pulsado ya no está: no es «aparece junto a»
    if (location.pathname !== ruta || !e.isConnected || capaActual() !== capa) return nada
    ;(window as any).nuevos = lista(capa).filter((x) => !controlesAntes.includes(x))
    if (i < camino.length - 1) continue
    const ahora = hojas(capa)
    const nuevas = ahora.filter((x) => !estaban.has(x) && !e.contains(x) && !flota(x) && !x.closest("[role=alert], [aria-live], .caution-text"))
    const mas = (window as any).nuevos.length
    // Cambiar de mes sustituye un contenido por otro: no aparece nada nuevo
    if (nuevas.length === 0 || antes.filter((x) => !x.isConnected).length >= nuevas.length) return { ...nada, mas }
    const primera = nuevas[0]
    const texto = (x: Element) => (x.textContent || x.getAttribute("aria-label") || x.tagName).trim().slice(0, 40)
    // Entre lo pulsado y lo nuevo, ¿algo que ya estaba y que no es de su mismo grupo (las demás opciones, su etiqueta)?
    const grupo = e.closest("[role=radiogroup], [role=group], [role=menu], fieldset, .chips, .row, label, summary, li") ?? e
    const enMedio = ahora.filter((x) => estaban.has(x) && !grupo.contains(x) && !x.contains(primera)
      && x.getBoundingClientRect().top >= e.getBoundingClientRect().bottom - 1 && x.getBoundingClientRect().bottom <= primera.getBoundingClientRect().top + 1)
    if (enMedio.length) return { ...nada, mas, fallo: `al pulsar «${nombre}» aparece «${texto(primera)}» detrás de «${enMedio.slice(0, 3).map(texto).join(" · ")}»` }
    if (primera.getBoundingClientRect().bottom < e.getBoundingClientRect().top) return { ...nada, mas, fallo: `al pulsar «${nombre}» aparece «${texto(primera)}» por encima` }
    // Lo que se abre desde una tarjeta sigue en ella: en un bloque aparte no se ve de qué es
    const tarjeta = e.closest(".module, .choice, .choice-open, .state")
    if (tarjeta && !tarjeta.contains(primera) && !primera.closest(".choice-open")?.contains(e)) return { ...nada, mas, fallo: `al pulsar «${nombre}» aparece «${texto(primera)}» fuera de su tarjeta` }
    return { ...nada, mas }
  }
  return nada
}, { camino, controles: CONTROLES, fuera: FUERA.source })

/** Cada control de `pantallas`, partiendo siempre de `abrir`; lo que se abre lejos. */
async function recorrer(page: Page, pantallas: Pantalla[], antes: () => Promise<void>) {
  const lejos = new Set<string>()
  for (const p of pantallas) {
    const abrir = async () => { await antes(); await p.llegar(page) }
    for (let n = 0; n < 60; n++) {
      await abrir()
      const r = await pulsar(page, [n])
      if (r.fin) break
      if (r.fallo) lejos.add(`${p.id}: ${r.fallo}`)
      // Y lo que se abre dentro de lo recién abierto
      for (let m = 0; m < Math.min(r.mas, 12); m++) {
        await abrir()
        const dentro = await pulsar(page, [n, m])
        if (dentro.fallo) lejos.add(`${p.id}, dentro: ${dentro.fallo}`)
      }
    }
  }
  return [...lejos]
}

test.beforeEach(async ({ page }) => {
  test.setTimeout(900_000)
  await page.setViewportSize({ width: 390, height: 844 })
  await page.route("**/api/**", (r) => r.fulfill({ status: 503, body: "" }))
  await page.emulateMedia({ reducedMotion: "reduce" })
})

/** Vuelve a dejar los datos de `alta` (y `llenar`) como estaban. */
const restaurar = async (page: Page) => {
  const datos = await page.evaluate(() => ({ ...localStorage }))
  return async () => {
    await page.evaluate((d) => { localStorage.clear(); for (const [k, v] of Object.entries(d)) localStorage.setItem(k, v as string) }, datos)
    await page.goto("/hoy")
  }
}

test("lo que aparece al pulsar sale junto a lo pulsado: antes del alta", async ({ page }) => {
  await page.goto("/")
  expect(await recorrer(page, ANTES, async () => { await page.evaluate(() => localStorage.clear()); await page.goto("/") })).toEqual([])
})

// Una importación o 1.310 filas por control, en sus propias pruebas
const MIRAR = [...DESPUES, ...HOJAS].filter((p) => !/actividad|biblioteca/.test(p.id))
for (const parte of [0, 1, 2]) test(`lo que aparece al pulsar sale junto a lo pulsado: todas las pantallas (${parte + 1} de 3)`, async ({ page }) => {
  await alta(page)
  expect(await recorrer(page, MIRAR.filter((_, i) => i % 3 === parte), await restaurar(page))).toEqual([])
})

test("lo que aparece al pulsar sale junto a lo pulsado: con un año de datos", async ({ page }) => {
  await alta(page)
  await llenar(page)
  expect(await recorrer(page, DESPUES.filter((p) => ["hoy", "hoy-detalle", "progreso", "progreso-medallas", "perfil"].includes(p.id)), await restaurar(page))).toEqual([])
})
