import { expect, test } from "@playwright/test"
import { alta } from "./alta"

// Trinquete de toques (auditoría UX, §4.A de R3a): cada tarea cuenta los toques desde Hoy recién abierta y no puede pasar de su meta.

test.use({ viewport: { width: 390, height: 844 } })

test("T7 · subir un widget y ponerlo ancho son 4 toques como mucho (d2, Editar Hoy)", async ({ page }) => {
  await alta(page)
  await page.getByRole("button", { name: "Añadir a Hoy" }).click()
  await page.getByRole("dialog", { name: "Añadir a Hoy" }).getByRole("button", { name: /^Sueño/ }).click()
  await page.getByRole("button", { name: /Medio · dos por fila/ }).click()  // preparación, no cuenta
  let toques = 0
  const toque = async (b: ReturnType<typeof page.getByRole>) => { await b.click(); toques++ }
  await toque(page.getByRole("button", { name: "Editar", exact: true }))
  await toque(page.getByRole("button", { name: "Subir Sueño" }))
  await toque(page.getByRole("group", { name: "Sueño" }).or(page.getByRole("region", { name: "Sueño" })).getByRole("radio", { name: "Ancho" }))
  await toque(page.getByRole("button", { name: "Listo" }))
  expect(toques).toBeLessThanOrEqual(4)
  await expect(page.locator(".widget h3")).toHaveText(["Sueño", "Esta semana"])
  await expect(page.getByRole("region", { name: "Sueño" })).toHaveClass(/wide/)
})
