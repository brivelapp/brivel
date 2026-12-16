import { expect, test, type Page } from "@playwright/test"
import { alta } from "./alta"

// «Editar Hoy» (d2, decisión 2 de Gabriel, 2026-12-09): ordenar con el teclado, con el puntero y con Subir y Bajar, el atrás del
// navegador que sale del modo y no de la app, el foco al salir y el anuncio de la posición (aria-live).

test.use({ viewport: { width: 390, height: 844 } })

async function conTres(page: Page) {
  await alta(page)
  for (const nombre of [/^Sueño/, /^Peso/]) {
    await page.getByRole("button", { name: "Añadir a Hoy" }).click()
    await page.getByRole("dialog", { name: "Añadir a Hoy" }).getByRole("button", { name: nombre }).click()
    await page.getByRole("button", { name: /Medio · dos por fila/ }).click()
  }
  await expect(page.locator(".widget h3")).toHaveText(["Esta semana", "Sueño", "Peso"])
}
const titulos = (page: Page) => page.locator(".widget h3")
const aviso = (page: Page) => page.locator("main p.sr-only[aria-live=polite]").first()

test("ordenar solo con el teclado: espacio coge, flechas mueven, espacio suelta y escape cancela, con anuncio en cada paso", async ({ page }) => {
  await conTres(page)
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  const asa = page.getByRole("button", { name: "Mover Peso" })
  await asa.focus()
  await page.keyboard.press("Space")
  await expect(aviso(page)).toContainText("Peso cogido, 3.º de 3")
  await page.keyboard.press("ArrowUp")
  await expect(aviso(page)).toHaveText("Peso, ahora 2.º de 3")
  await expect(titulos(page)).toHaveText(["Esta semana", "Peso", "Sueño"])
  await expect(asa).toBeFocused()  // el foco sigue en lo que se mueve
  await page.keyboard.press("ArrowUp")
  await expect(aviso(page)).toHaveText("Peso, ahora 1.º de 3")
  await page.keyboard.press("Escape")  // cancela: vuelve a donde estaba
  await expect(aviso(page)).toHaveText("Movimiento cancelado")
  await expect(titulos(page)).toHaveText(["Esta semana", "Sueño", "Peso"])
  await page.keyboard.press("Enter")
  await page.keyboard.press("ArrowUp")
  await page.keyboard.press("Space")  // suelta
  await expect(aviso(page)).toHaveText("Peso, ahora 2.º de 3")
  await expect(titulos(page)).toHaveText(["Esta semana", "Peso", "Sueño"])
  await page.reload()
  await expect(titulos(page)).toHaveText(["Esta semana", "Peso", "Sueño"])  // se guarda en este navegador
})

test("ordenar con el puntero: se arrastra el asa y el orden se guarda al soltar", async ({ page }) => {
  await conTres(page)
  await page.setViewportSize({ width: 390, height: 1800 })  // los tres a la vista: el ratón solo llega a lo que se ve
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  const asa = (await page.getByRole("button", { name: "Mover Peso" }).boundingBox())!
  const primera = (await page.getByRole("region", { name: "Esta semana" }).boundingBox())!
  await page.mouse.move(asa.x + asa.width / 2, asa.y + asa.height / 2)
  await page.mouse.down()
  await page.mouse.move(asa.x + 20, primera.y + 10, { steps: 12 })
  await expect(titulos(page)).toHaveText(["Peso", "Esta semana", "Sueño"])  // los demás se apartan
  await expect(page.getByRole("region", { name: "Peso" })).toHaveClass(/dragging/)
  await page.mouse.up()
  await expect(aviso(page)).toHaveText("Peso, ahora 1.º de 3")
  await expect(titulos(page)).toHaveText(["Peso", "Esta semana", "Sueño"])
  await page.getByRole("button", { name: "Listo" }).click()
  await page.reload()
  await expect(titulos(page)).toHaveText(["Peso", "Esta semana", "Sueño"])
})

test("Subir y Bajar están siempre a la vista, son SVG de 44 px, se apagan en los extremos y anuncian el resultado", async ({ page }) => {
  await conTres(page)
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  for (const t of ["Esta semana", "Sueño", "Peso"]) for (const v of ["Subir", "Bajar"]) {
    const b = page.getByRole("button", { name: `${v} ${t}` })
    const r = (await b.boundingBox())!
    expect(r.width).toBeGreaterThanOrEqual(44); expect(r.height).toBeGreaterThanOrEqual(44)
    expect(await b.locator("span.icon").count(), "un SVG, no un carácter").toBe(1)
    expect(await b.innerText()).toBe("")
  }
  await expect(page.getByRole("button", { name: "Subir Esta semana" })).toBeDisabled()
  await expect(page.getByRole("button", { name: "Bajar Peso" })).toBeDisabled()
  // Ni «Medio» ni «Ancho» escritos: el tamaño va dibujado
  await expect(page.getByRole("region", { name: "Sueño" })).not.toContainText(/Medio|Ancho/)
  await page.getByRole("button", { name: "Bajar Sueño" }).click()
  await expect(aviso(page)).toHaveText("Sueño, ahora 3.º de 3")
  await expect(page.getByRole("button", { name: "Bajar Sueño" })).toBeDisabled()
  await expect(page.getByRole("button", { name: "Subir Sueño" })).toBeFocused()  // el foco pasa al otro botón
  await page.getByRole("region", { name: "Peso" }).getByRole("button", { name: "Quitar de Hoy" }).click()
  await expect(titulos(page)).toHaveText(["Esta semana", "Sueño"])
})

test("el atrás del navegador sale del modo y no de la app; al salir el foco vuelve a «Editar» y se anuncia", async ({ page }) => {
  await conTres(page)
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  await expect(page).toHaveURL(/\/hoy\/editar$/)
  await page.goBack()
  await expect(page).toHaveURL(/\/hoy$/)
  await expect(page.getByRole("button", { name: "Editar", exact: true })).toBeFocused()
  await expect(page.getByRole("button", { name: "Subir Sueño" })).toHaveCount(0)
  await expect(aviso(page)).toHaveText("Modo de edición cerrado")
  await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()  // seguimos en Brivel
  // Con «Listo», lo mismo
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  await page.getByRole("button", { name: "Listo" }).click()
  await expect(page).toHaveURL(/\/hoy$/)
  await expect(page.getByRole("button", { name: "Editar", exact: true })).toBeFocused()
  // Recargado dentro del modo, «Listo» también sale
  await page.getByRole("button", { name: "Editar", exact: true }).click()
  await page.reload()
  await page.getByRole("button", { name: "Listo" }).click()
  await expect(page.getByRole("button", { name: "Editar", exact: true })).toBeFocused()
})

test("el menú «⋯» sigue sin «Ordenar» y al cerrarlo el foco vuelve a «Opciones de …»", async ({ page }) => {
  await conTres(page)
  const opciones = page.getByRole("button", { name: "Opciones de Sueño" })
  await opciones.click()
  await expect(page.getByRole("menuitem", { name: /Ordenar/ })).toHaveCount(0)
  await expect(page.getByRole("menuitem", { name: "Quitar de Hoy" })).toBeVisible()
  await page.keyboard.press("Escape")
  await expect(opciones).toBeFocused()
  await opciones.click()
  await page.getByRole("menuitemradio", { name: /Ancho/ }).click()
  await expect(opciones).toBeFocused()
})
