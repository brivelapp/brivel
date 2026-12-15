import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// Los errores de sincronización, en llano y con su salida (UX T6, P8). El texto lo pone el núcleo (SyncErrors.kt): aquí
// se comprueba que la web lo pinta tal cual y que el 401 lleva a unirse.

// Un código bien formado (27 letras con su dígito de control, SyncCode.kt): lo que falla es el servidor, no el código
const ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
const CUERPO = "0123456789ABCDEFGHJKMNPQRS"
const control = [...CUERPO].reverse().reduce((suma, c, i) => {
  const x = (i % 2 === 0 ? 2 : 1) * ALFABETO.indexOf(c)
  return suma + Math.floor(x / 32) + (x % 32)
}, 0)
const CODIGO = (CUERPO + ALFABETO[(32 - (control % 32)) % 32]).replace(/(.{3})/g, "$1 ").trim()

async function irAUnirse(page: Page) {
  await page.goto("/perfil/ajustes/dispositivos")
  await page.getByRole("button", { name: "Tengo un código" }).click()
  await page.getByRole("checkbox", { name: /Acepto que Brivel guarde/ }).check()
  await page.getByRole("checkbox", { name: /14 años o más/ }).check()
}

test("sin red, el aviso dice «Sin conexión» y no «Failed to fetch»", async ({ page }) => {
  await alta(page)
  await irAUnirse(page)
  await page.route("**/api/boveda", (route) => route.abort("internetdisconnected"))
  await page.getByLabel("Código del otro dispositivo").fill(CODIGO)
  await page.getByRole("button", { name: "Unirse", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText("Sin conexión. Tus datos siguen aquí; prueba cuando vuelva la red.")
})

test("un 429 dice que lo pruebe dentro de un minuto, con las palabras del núcleo", async ({ page }) => {
  await alta(page)
  await irAUnirse(page)
  await page.route("**/api/boveda", (route) => route.fulfill({ status: 429, json: { error: "Demasiadas peticiones: espera un minuto" } }))
  await page.getByLabel("Código del otro dispositivo").fill(CODIGO)
  await page.getByRole("button", { name: "Unirse", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText("Muchos intentos seguidos: prueba dentro de un minuto.")
})

test("un 502 de un proxy no enseña su página", async ({ page }) => {
  await alta(page)
  await irAUnirse(page)
  await page.route("**/api/boveda", (route) => route.fulfill({ status: 502, contentType: "text/html", body: "<html>Bad gateway</html>" }))
  await page.getByLabel("Código del otro dispositivo").fill(CODIGO)
  await page.getByRole("button", { name: "Unirse", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText("El servidor no responde ahora mismo: prueba dentro de un rato.")
})

test("un 401 al unirse se queda en «El código no es válido»", async ({ page }) => {
  await alta(page)
  await irAUnirse(page)
  await page.route("**/api/boveda", (route) => route.fulfill({ status: 401, json: { error: "Falta el token de sincronización o no es válido" } }))
  await page.getByLabel("Código del otro dispositivo").fill(CODIGO)
  await page.getByRole("button", { name: "Unirse", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText("El código no es válido: revisa las letras")
  await expect(page.getByRole("button", { name: "Unirlo" })).toHaveCount(0)
})

test("un 401 al sincronizar lleva «Unirlo», que abre la vista de unirse con el código", async ({ page }) => {
  await alta(page)
  // Activa la sincronización con un servidor falso que acepta la primera subida
  let rechazar = false
  await page.route("**/api/boveda", (route) => {
    if (rechazar) return route.fulfill({ status: 401, json: { error: "Falta el token de sincronización o no es válido" } })
    // La primera vez no hay copia (404) y la subida inicial se acepta
    return route.request().method() === "GET" ? route.fulfill({ status: 404, json: { error: "No hay copia" } }) : route.fulfill({ status: 200, headers: { ETag: '"1"' }, body: "" })
  })
  await page.goto("/perfil/ajustes/dispositivos")
  await page.getByRole("button", { name: "Activar", exact: true }).click()
  await page.getByRole("checkbox", { name: /Acepto que Brivel guarde/ }).check()
  await page.getByRole("checkbox", { name: /14 años o más/ }).check()
  await page.getByRole("button", { name: "Activar", exact: true }).click()
  await page.getByRole("button", { name: "Ya lo he apuntado" }).click()
  await expect(page.getByRole("heading", { name: "Sincronización activada" })).toBeVisible()
  rechazar = true
  await page.getByRole("button", { name: "Sincronizar ahora" }).click()
  const aviso = page.locator(".notice")
  await expect(aviso.getByRole("status")).toHaveText("Este dispositivo ya no está unido a tu copia. Vuelve a unirlo con el código.")
  await aviso.getByRole("button", { name: "Unirlo" }).click()
  await expect(page.getByRole("heading", { name: "Unirse con un código" })).toBeVisible()
  await expect(page.getByLabel("Código del otro dispositivo")).toBeVisible()
})

test("el código se agrupa de tres en tres mientras se escribe, sin corrector ni minúsculas", async ({ page }) => {
  await alta(page)
  await irAUnirse(page)
  const campo = page.getByLabel("Código del otro dispositivo")
  await expect(campo).toHaveAttribute("autocapitalize", "characters")
  await expect(campo).toHaveAttribute("spellcheck", "false")
  await expect(campo).toHaveAttribute("autocomplete", "off")
  await campo.pressSequentially("abcdefghj")
  await expect(campo).toHaveValue("ABC DEF GHJ")
  await campo.fill("abc-def ghj")
  await expect(campo).toHaveValue("ABC DEF GHJ")
  await campo.fill(CODIGO.toLowerCase().replace(/ /g, "-"))
  await expect(campo).toHaveValue(CODIGO)
  // Lo que se envía al núcleo va sin espacios
  let enviado = ""
  await page.route("**/api/boveda", (route) => { enviado = route.request().headers()["authorization"] ?? ""; return route.fulfill({ status: 404, json: { error: "No hay copia" } }) })
  await page.getByRole("button", { name: "Unirse", exact: true }).click()
  await expect(page.getByRole("status")).toHaveText("No hay ninguna copia con ese código: revísalo en el otro dispositivo")
  expect(enviado).toMatch(/^Bearer /)
})

test("«Tus medidas» se envía con Enter y el error queda junto al campo", async ({ page }) => {
  await alta(page)
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Progreso" }).click()
  await page.getByRole("button", { name: /^Tus medidas/ }).click()
  const campo = page.getByLabel("Valor (kg)")
  await expect(campo).toHaveAttribute("enterkeyhint", "done")
  await expect(page.getByText("Válido: entre 20 y 400 kg")).toBeVisible()
  await campo.fill("5")
  await campo.press("Enter")
  await expect(campo).toHaveAttribute("aria-invalid", "true")
  await expect(page.locator("#medida-error")).toHaveText("Peso: entre 20 y 400 kg")
  await expect(campo).toHaveAttribute("aria-describedby", "medida-error medida-rango")
  await expect(campo).toBeFocused()
  await campo.fill("72,5")
  await expect(campo).not.toHaveAttribute("aria-invalid", "true")
  await campo.press("Enter")
  await expect(page.getByRole("status")).toHaveText("Medida apuntada")
  await expect(campo).toHaveValue("")
})

test("el año de nacimiento del Perfil se autocompleta y marca el error", async ({ page }) => {
  await alta(page)
  await page.goto("/perfil")
  await page.getByText("Año de nacimiento").click()
  const campo = page.getByLabel("Para calcular tus zonas de pulso")
  await expect(campo).toHaveAttribute("autocomplete", "bday-year")
  await campo.fill("2020")
  await expect(campo).toHaveAttribute("aria-invalid", "true")
  await expect(campo).toHaveAttribute("aria-describedby", "anio-error")
})

test("intervals.icu avisa antes de conectar de que en el navegador dura hasta cerrar la pestaña", async ({ page }) => {
  await alta(page)
  await page.goto("/perfil/ajustes/intervals")
  const aviso = page.getByText("En el navegador, la conexión dura hasta que cierres la pestaña. Para tenerla siempre, conéctalo en la app del móvil y sincroniza.")
  await expect(aviso).toBeVisible()
  const antes = await aviso.evaluate((a) => a.compareDocumentPosition(document.querySelector("button.secondary")!) & Node.DOCUMENT_POSITION_FOLLOWING)
  expect(antes).toBeTruthy()  // va antes del botón de conectar
})
