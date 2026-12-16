import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// T8.3 (R4 §P-07, opción A): tokens de movimiento, View Transitions entre pantallas como mejora progresiva y «reducir
// movimiento» leído en un solo sitio (styles.css, que movimiento.ts consulta). Sin el ajuste hay transición; con él, ninguna.

test.use({ viewport: { width: 390, height: 844 } })

/** Apunta cada transición de pantalla que pide la web y, cuando está lista, qué animaciones del navegador lleva. */
const espiar = (page: Page) => page.addInitScript(() => {
  const w = window as unknown as { __vt: { dir?: string; animaciones: { pseudo: string; ms: number }[] }[] }
  w.__vt = []
  const original = document.startViewTransition?.bind(document)
  if (!original) return
  document.startViewTransition = ((cb: () => void) => {
    const t = original(cb)
    const caso: (typeof w.__vt)[number] = { dir: document.documentElement.dataset.transicion, animaciones: [] }
    w.__vt.push(caso)
    t.ready.then(() => {
      for (const a of document.getAnimations()) {
        const e = a.effect as KeyframeEffect
        if (e.pseudoElement?.startsWith("::view-transition")) caso.animaciones.push({ pseudo: e.pseudoElement, ms: Number(e.getTiming().duration) })
      }
    }, () => {})
    return t
  }) as typeof document.startViewTransition
})
const transiciones = (page: Page) => page.evaluate(() => (window as unknown as { __vt: unknown[] }).__vt) as Promise<{ dir?: string; animaciones: { pseudo: string; ms: number }[] }[]>
const entrarEnSesiones = async (page: Page) => {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar", exact: true }).click()
  await page.getByRole("button", { name: /^Sesiones/ }).click()
  await expect(page).toHaveURL(/\/entrenar\/sesiones$/)
  // mientras dura la transición, su capa tapa la página y se come los toques
  await page.waitForFunction(() => !document.documentElement.dataset.transicion)
}

test.describe("con movimiento", () => {
  test.beforeEach(async ({ page }) => { await espiar(page); await alta(page) })

  test("abrir una subpantalla empuja con --motion-medium y el atrás del navegador lo deshace", async ({ page }) => {
    test.skip(!(await page.evaluate(() => !!document.startViewTransition)), "este navegador no tiene View Transitions: cambia de golpe")
    await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar", exact: true }).click()
    expect(await transiciones(page), "cambiar de pestaña no se anima").toHaveLength(0)
    await page.getByRole("button", { name: /^Sesiones/ }).click()
    await expect.poll(async () => (await transiciones(page))[0]?.animaciones.length).toBeGreaterThan(0)
    const [ida] = await transiciones(page)
    expect(ida.dir).toBe("adelante")
    expect(ida.animaciones.map((a) => a.pseudo).sort()).toEqual(["::view-transition-new(pantalla)", "::view-transition-old(pantalla)"])
    expect(ida.animaciones.every((a) => a.ms === 300), JSON.stringify(ida.animaciones)).toBe(true)
    await page.goBack()
    await expect.poll(async () => (await transiciones(page)).length).toBe(2)
    expect((await transiciones(page))[1].dir).toBe("atras")
    await expect(page).toHaveURL(/\/entrenar$/)
    await expect(page.getByRole("heading", { level: 1, name: "Entrenar" })).toBeVisible()
  })

  test("«Editar Hoy» no se anima y su atrás sigue saliendo del modo", async ({ page }) => {
    await page.getByRole("button", { name: "Añadir a Hoy" }).click()  // con un widget puesto, aparece «Editar»
    await page.getByRole("dialog", { name: "Añadir a Hoy" }).getByRole("button", { name: /^Sueño/ }).click()
    await page.getByRole("button", { name: /Medio · dos por fila/ }).click()
    await page.getByRole("button", { name: "Editar", exact: true }).click()
    await expect(page).toHaveURL(/\/hoy\/editar$/)
    await page.goBack()
    await expect(page).toHaveURL(/\/hoy$/)
    expect(await transiciones(page)).toHaveLength(0)
  })

  test("al pulsar un botón se encoge con --motion-press", async ({ page }) => {
    await entrarEnSesiones(page)
    const boton = page.getByRole("button", { name: "Volver" }).first()
    const caja = (await boton.boundingBox())!
    await page.mouse.move(caja.x + caja.width / 2, caja.y + caja.height / 2)
    await page.mouse.down()
    await expect(boton).toHaveCSS("transition-duration", "0.1s, 0.1s")
    await expect(boton).toHaveCSS("transform", /matrix\(0\.98, 0, 0, 0\.98/)
    await page.mouse.up()
  })
})

test.describe("con «reducir movimiento»", () => {
  test.use({ reducedMotion: "reduce" })
  test.beforeEach(async ({ page }) => { await espiar(page); await alta(page) })

  test("los tokens valen 0, la subpantalla cambia de golpe y no hay ninguna transición", async ({ page }) => {
    for (const t of ["--motion-press", "--motion-short", "--motion-medium", "--motion-countdown"]) {
      expect(await page.evaluate((n) => getComputedStyle(document.documentElement).getPropertyValue(n).trim(), t), t).toBe("0s")
    }
    await entrarEnSesiones(page)
    await expect(page.getByRole("heading", { level: 1, name: /Sesiones/ })).toBeFocused()
    await page.goBack()
    await expect(page).toHaveURL(/\/entrenar$/)
    expect(await transiciones(page), "con el ajuste no se pide ninguna transición").toHaveLength(0)
    expect(await page.evaluate(() => document.getAnimations().length)).toBe(0)
  })

  test("pulsar no encoge ni anima el botón", async ({ page }) => {
    await entrarEnSesiones(page)
    const boton = page.getByRole("button", { name: "Volver" }).first()
    const caja = (await boton.boundingBox())!
    await page.mouse.move(caja.x + caja.width / 2, caja.y + caja.height / 2)
    await page.mouse.down()
    await expect(boton).toHaveCSS("transition-duration", "0s, 0s")
    await expect(boton).toHaveCSS("transform", "matrix(1, 0, 0, 1, 0, 0)")
    await page.mouse.up()
  })
})
