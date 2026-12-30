import { expect, test } from "@playwright/test"
import { alta } from "./alta"

// Un mono: pulsa, escribe y navega al azar. La app no puede dar un error, quedarse en blanco ni dejar de responder, y lo
// guardado tiene que poder abrirse después. MONO=<semillas> y PASOS=<n> para una sesión larga; en cada cambio, unas pocas.
const SEMILLAS = Number(process.env.MONO ?? 4)
const PASOS = Number(process.env.PASOS ?? 120)
const DESDE = Number(process.env.DESDE ?? 1)
const TEXTOS = ["", "0", "-5", "99999999999", "1e309", "NaN", "12,5", "٣", "🏃‍♀️🏃‍♀️", "<img src=x onerror=alert(1)>", "'; drop table--", "a".repeat(3000), "2026-02-31", " ", "‮atrás"]
// Lo que sale de la app o abre un selector del sistema
const FUERA = /^(Exportar mis datos|Importar|Elegir archivo|Guardar una copia|Ir a Garmin|Conectar con|Enviar)/

/** Al azar pero repetible: mulberry32. */
const azar = (semilla: number) => () => { semilla = (semilla + 0x6D2B79F5) | 0; let t = Math.imul(semilla ^ (semilla >>> 15), 1 | semilla); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296 }

for (let semilla = DESDE; semilla < DESDE + SEMILLAS; semilla++) {
  test(`mono ${semilla}: ${PASOS} pasos al azar no rompen nada`, async ({ page }) => {
    test.setTimeout(60_000 + PASOS * 1_000)
    const r = azar(semilla)
    const errores: string[] = []
    const pasos: string[] = []
    page.on("pageerror", (e) => errores.push(`${e.stack ?? e}`.slice(0, 600)))
    page.on("console", (m) => { if (m.type() === "error" && !/ERR_|Failed to load resource/.test(m.text())) errores.push(m.text().slice(0, 600)) })
    page.on("dialog", (d) => { errores.push(`diálogo del navegador: ${d.message()}`); void d.dismiss() })
    await page.route("**/api/**", (ruta) => ruta.fulfill({ status: 503, body: "<html>caído</html>" }))
    await page.route(/^https:\/\/(?!127)/, (ruta) => ruta.abort())
    await page.setViewportSize({ width: 390, height: 844 })
    await alta(page)
    for (let i = 0; i < PASOS && errores.length === 0; i++) {
      const suerte = r()
      if (suerte < 0.03) { pasos.push("atrás"); await page.goBack().catch(() => null) }
      else if (suerte < 0.05) { pasos.push("recargar"); await page.reload() }
      else if (suerte < 0.07) { pasos.push("Escape"); await page.keyboard.press("Escape") }
      else {
        // De lo que hay a la vista y encima de todo; una hoja abierta tapa lo de debajo
        const hecho = await page.evaluate(({ a, b, textos, fuera }) => {
          const capa = [...document.querySelectorAll("dialog[open]")].at(-1) ?? document.body
          const cosas = [...capa.querySelectorAll<HTMLElement>("button, summary, input, select, [role=button], [role=radio]")].filter((e) => {
            const nombre = (e.getAttribute("aria-label") ?? e.textContent ?? "").trim()
            return e.getClientRects().length > 0 && !(e as HTMLButtonElement).disabled && !new RegExp(fuera).test(nombre) && (e as HTMLInputElement).type !== "file"
          })
          const e = cosas[Math.floor(a * cosas.length)]
          if (!e) return "nada que pulsar"
          const nombre = (e.getAttribute("aria-label") ?? e.closest("label")?.textContent ?? e.textContent ?? "").trim().replace(/\s+/g, " ").slice(0, 50)
          if (e instanceof HTMLSelectElement) { e.selectedIndex = Math.floor(b * e.options.length); e.dispatchEvent(new Event("change", { bubbles: true })); return `elegir en «${nombre}»` }
          if (e instanceof HTMLInputElement && !["checkbox", "radio"].includes(e.type)) {
            const v = textos[Math.floor(b * textos.length)]
            Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(e, v)  // como si se tecleara: React lo ve
            e.dispatchEvent(new Event("input", { bubbles: true })); e.dispatchEvent(new Event("change", { bubbles: true })); e.blur()
            return `escribir «${v.slice(0, 20)}» en «${nombre}»`
          }
          e.click()
          return `pulsar «${nombre}»`
        }, { a: r(), b: r(), textos: TEXTOS, fuera: FUERA.source })
        pasos.push(hecho)
      }
      await page.waitForTimeout(15)
      if ((await page.locator("#root").innerText()).trim().length < 5) errores.push("pantalla en blanco")
    }
    expect(errores, `tras: ${pasos.slice(-12).join(" → ")}`).toEqual([])
    // Lo guardado se vuelve a abrir, sin nada apartado por ilegible
    await page.goto("/")
    await expect(page.locator("h1").first()).toBeVisible()
    expect(await page.evaluate(() => localStorage.getItem("brivel.data.rescate"))).toBeNull()
  })
}
