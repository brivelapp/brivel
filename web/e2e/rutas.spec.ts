import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"
import { ANTES, DESPUES } from "./mapa"

// Rutas de la web (src/ruta.ts, esquema de R2 en la auditoría UX del 2026-12-03): cada pantalla tiene su dirección, el
// atrás y el adelante del navegador no sacan de Brivel, recargar deja en la misma pantalla y al volver se recupera el
// desplazamiento, los pliegues abiertos y el foco (R4 P-05).

const errors: string[] = []
const ruta = (page: Page) => new URL(page.url()).pathname
const h1 = (page: Page, texto: string) => expect(page.getByRole("heading", { level: 1, name: texto, exact: true })).toBeVisible()
const seccion = (page: Page, nombre: string) =>
  page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: nombre, exact: true }).click()

test.beforeEach(({ page }) => {
  errors.length = 0
  page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()) })
  page.on("pageerror", (e) => errors.push(String(e)))
})
test.afterEach(() => { expect(errors, "errores en la consola del navegador").toEqual([]) })

test("cada pantalla del mapa tiene su dirección y se abre por ella", async ({ page }) => {
  test.setTimeout(120_000)
  for (const p of ANTES) {
    await test.step(p.id, async () => {
      await page.goto("/")
      await p.llegar(page)
      expect(ruta(page)).toBe(p.ruta)
      await page.goto(p.ruta)  // una pestaña nueva con esa dirección
      await p.ver(page)
    })
  }
  await alta(page)
  for (const p of DESPUES) {
    await test.step(p.id, async () => {
      await page.goto("/hoy")
      await p.llegar(page)
      expect(ruta(page)).toBe(p.ruta)
      await page.goto(p.ruta)
      await p.ver(page)
      expect(ruta(page)).toBe(p.ruta)
    })
  }
})

test("con datos, la portada lleva a Hoy, y lo legal está en Ajustes, que se abre arriba (R3c P6, UX-R11-005)", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 500 })
  await alta(page)
  await page.goto("/")
  await h1(page, "Hoy")
  await expect(page).toHaveURL(/\/hoy$/)  // cambia un instante después de pintarse
  await expect(page.getByRole("contentinfo")).toHaveCount(0)  // el pie, solo en la portada
  await seccion(page, "Perfil")
  await page.evaluate(() => scrollTo(0, document.documentElement.scrollHeight))
  expect(await page.evaluate(() => scrollY)).toBeGreaterThan(0)
  await page.getByRole("button", { name: "Ajustes" }).click()
  await h1(page, "Ajustes")
  expect(await page.evaluate(() => scrollY)).toBe(0)
  const tusDatos = page.getByRole("region", { name: "Tus datos" })
  await expect(tusDatos.getByRole("button", { name: "Borrar mis datos" })).toBeVisible()
  await page.getByRole("button", { name: /^Privacidad, términos y código/ }).click()
  await h1(page, "Sobre Brivel")
  expect(ruta(page)).toBe("/perfil/ajustes/sobre-brivel")
  expect(await page.getByRole("link", { name: "Política de privacidad" }).evaluate((a: HTMLAnchorElement) => new URL(a.href).pathname)).toBe("/privacidad")
  expect(await page.getByRole("link", { name: "Términos" }).evaluate((a: HTMLAnchorElement) => new URL(a.href).pathname)).toBe("/terminos")
})

test("la línea del objetivo en Hoy lleva a Perfil → Objetivo, su único sitio (decisión 7)", async ({ page }) => {
  await alta(page)
  await page.getByRole("button", { name: /^Fuerza y músculo/ }).click()
  await h1(page, "Objetivo")
  expect(ruta(page)).toBe("/perfil/objetivo")
  await expect(page.getByRole("button", { name: "Cambiar objetivo" })).toBeVisible()
  await page.goBack()
  await h1(page, "Hoy")
})

test("atrás y adelante del navegador se quedan en Brivel, y recargar deja en la misma pantalla", async ({ page }) => {
  await alta(page)
  await seccion(page, "Entrenar")
  await page.getByRole("button", { name: /^Biblioteca de ejercicios/ }).click()
  await h1(page, "Biblioteca de ejercicios")
  await expect(page).toHaveTitle("Biblioteca de ejercicios · Brivel")
  await page.goBack()
  await h1(page, "Entrenar")
  await page.goBack()
  await h1(page, "Hoy")
  await page.goForward()
  await h1(page, "Entrenar")
  await page.goForward()
  await h1(page, "Biblioteca de ejercicios")
  await page.reload()
  await h1(page, "Biblioteca de ejercicios")
  // «‹» hace lo mismo que el atrás: vuelve a la pantalla de antes sin apuntar otra en el historial
  await page.getByRole("button", { name: "Volver a Entrenar" }).click()
  await h1(page, "Entrenar")
  await page.goBack()
  await h1(page, "Hoy")
  // Abierta directamente (sin pantalla de antes en Brivel), «‹» lleva a la de arriba
  await page.goto("/perfil/ajustes/dispositivos")
  await page.getByRole("button", { name: "Volver a Ajustes" }).click()
  await h1(page, "Ajustes")
  expect(ruta(page)).toBe("/perfil/ajustes")
})

test("al volver se recupera el desplazamiento, el pliegue abierto y el foco (R4 P-05)", async ({ page }) => {
  await page.setViewportSize({ width: 420, height: 500 })
  await alta(page)
  await seccion(page, "Perfil")
  const pliegue = (nombre: string) => page.locator("details.fold", { has: page.locator("summary", { hasText: nombre }) })
  for (const volver of [() => page.goBack(), () => page.getByRole("button", { name: "Volver a Perfil" }).click()]) {
    await pliegue("Fuerza").locator("summary").click()
    await page.evaluate(() => scrollTo(0, document.documentElement.scrollHeight))
    const y = await page.evaluate(() => scrollY)
    expect(y).toBeGreaterThan(100)
    await page.getByRole("button", { name: /^Zapatillas y bicis/ }).click()
    await h1(page, "Zapatillas y bicis")
    expect(await page.evaluate(() => scrollY)).toBe(0)  // la pantalla nueva empieza arriba, con el foco en su título
    await expect(page.getByRole("heading", { level: 1 })).toBeFocused()
    await volver()
    await h1(page, "Perfil")
    await expect(pliegue("Fuerza")).toHaveAttribute("open", "")
    await expect(pliegue("Tu nivel")).not.toHaveAttribute("open", "")
    expect(await page.evaluate(() => scrollY)).toBe(y)
    await expect(page.getByRole("button", { name: /^Zapatillas y bicis/ })).toBeFocused()
    await pliegue("Fuerza").locator("summary").click()  // cerrado otra vez para la segunda vuelta
  }
})

test("la vuelta de Garmin termina la conexión aunque no se abra su fila (UX-R02-002)", async ({ page }) => {
  await alta(page)
  // La clave que startGarmin deja en IndexedDB antes de ir a Garmin
  await page.evaluate(async () => {
    const keys = await crypto.subtle.generateKey({ name: "X25519" }, true, ["deriveBits"]) as CryptoKeyPair
    const b64 = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "")
    const pending = { state: "estado", publicKey: b64(new Uint8Array(await crypto.subtle.exportKey("raw", keys.publicKey))),
      privateKey: b64(new Uint8Array(await crypto.subtle.exportKey("pkcs8", keys.privateKey)).slice(-32)) }
    await new Promise((ok, mal) => {
      const open = indexedDB.open("brivel", 1)
      open.onupgradeneeded = () => open.result.createObjectStore("sync")
      open.onsuccess = () => {
        const tx = open.result.transaction("sync", "readwrite")
        tx.objectStore("sync").put(pending, "garmin-pending")
        tx.oncomplete = ok
        tx.onerror = mal
      }
    })
  })
  const claims: string[] = []
  await page.route("**/api/garmin/**", (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith("/claim")) { claims.push(route.request().postData() ?? ""); return route.fulfill({ json: { token: "buzon" } }) }
    if (path.endsWith("/inbox")) return route.fulfill({ json: { items: [], more: false } })
    return route.fulfill({ status: 404 })
  })
  await page.goto("/#garmin=vuelta")  // la dirección de vuelta que pone el relevo
  await h1(page, "Garmin Connect™")
  await expect(page.getByRole("status")).toHaveText("Garmin conectado: los datos llegan cuando sincronices el reloj")
  expect(claims).toEqual([JSON.stringify({ state: "estado", code: "vuelta" })])
  expect(page.url()).not.toContain("#garmin")  // al recargar no vuelve a empezar
  expect(ruta(page)).toBe("/perfil/ajustes/garmin")
  expect(await page.locator(".garmin-title img").first().evaluate((i: HTMLImageElement) => i.naturalWidth)).toBeGreaterThan(0)
  await page.getByRole("button", { name: "Volver a Ajustes" }).click()
  await expect(page.locator("button.settings-row", { hasText: "Garmin Connect™" })).toContainText("Conectado")
})

test("una dirección que no existe dice que no existe y lleva a Hoy", async ({ page }) => {
  await alta(page)
  await page.goto("/entrenar/no-existe")
  await h1(page, "No encontrado")
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute("content", "noindex")
  await page.getByRole("button", { name: "Ir a Hoy" }).click()
  await h1(page, "Hoy")
  await expect(page.locator('meta[name="robots"]')).toHaveCount(0)
})

test("quien ya tiene datos no ve la portada mientras arranca la app (UX-R10W-003)", async ({ page }) => {
  const portada = page.getByRole("heading", { name: "El sistema operativo de tu cuerpo" })
  await page.route("**/assets/*.js", (r) => r.abort())  // la app sin arrancar: solo el HTML de index.html
  await page.goto("/")
  await expect(portada).toBeVisible()  // sin datos, la portada estática (buscadores y quien no tiene JavaScript)
  await page.evaluate(() => localStorage.setItem("brivel.data", "{}"))
  await page.reload()
  await expect(portada).toBeHidden()
  errors.length = 0  // el script cortado a propósito
})

test("«Cambiar objetivo» no lo borra al empezar: «Atrás» y el atrás del navegador lo dejan igual (R3c P1)", async ({ page }) => {
  await alta(page)
  const dialogos: string[] = []
  page.on("dialog", (d) => { dialogos.push(d.message()); void d.dismiss() })
  const objetivo = () => page.evaluate(() => JSON.parse(localStorage.getItem("brivel.data")!).goal?.kind)
  await seccion(page, "Perfil")
  await page.getByRole("button", { name: /^Objetivo/ }).click()
  for (const salir of [() => page.getByRole("button", { name: "Atrás" }).click(), () => page.goBack()]) {
    await page.getByRole("button", { name: "Cambiar objetivo" }).click()
    await h1(page, "¿Cómo quieres usar Brivel?")
    expect(ruta(page)).toBe("/perfil/objetivo/cambiar")
    expect(await objetivo()).toBe("STRENGTH")  // sigue ahí hasta guardar otro
    await salir()
    await h1(page, "Objetivo")
    await expect(page.getByRole("heading", { name: "Fuerza y músculo" })).toBeVisible()
  }
  // Recargar a mitad deja en la pregunta; cambiarlo de verdad sigue funcionando y vuelve al objetivo
  await page.getByRole("button", { name: "Cambiar objetivo" }).click()
  await page.reload()
  await h1(page, "¿Cómo quieres usar Brivel?")
  await page.getByRole("radio", { name: /Cardio y salud/ }).click()
  await page.getByRole("button", { name: "Guardar objetivo" }).click()
  await h1(page, "Objetivo")
  await expect(page.getByRole("heading", { name: "Cardio y salud" })).toBeVisible()
  expect(await objetivo()).toBe("FITNESS")
  expect(dialogos, "sin confirm(): se puede cancelar").toEqual([])
})

test("Ajustes abierto desde Progreso dice «Volver a Progreso» y vuelve allí; desde Perfil, a Perfil", async ({ page }) => {
  await alta(page)
  await seccion(page, "Progreso")
  await page.getByRole("button", { name: "Ir a Ajustes" }).click()
  await h1(page, "Ajustes")
  await page.locator("button.settings-row", { hasText: "Garmin Connect™" }).click()
  await page.getByRole("button", { name: "Volver a Ajustes" }).click()
  await page.getByRole("button", { name: "Volver a Progreso" }).click()  // también tras entrar y salir de una página de Ajustes
  await h1(page, "Progreso")
  await seccion(page, "Perfil")
  await page.getByRole("button", { name: "Ajustes", exact: true }).click()
  await page.getByRole("button", { name: "Volver a Perfil" }).click()
  await h1(page, "Perfil")
})
