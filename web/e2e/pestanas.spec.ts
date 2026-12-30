import { expect, test } from "@playwright/test"
import { alta } from "./alta"

// Dos pestañas de Brivel a la vez (2026-12-30): cada una tenía su copia en memoria y la que guardaba la última borraba lo
// apuntado en la otra. Ahora lo que guarda una llega a la otra al momento.
test("lo apuntado en una pestaña no se pierde al apuntar en otra", async ({ page, context }) => {
  await alta(page)
  const otra = await context.newPage()
  await otra.goto("/hoy")
  await expect(otra.getByRole("button", { name: "Entrenar ahora" })).toBeVisible()

  // En la primera se apunta una serie; en la segunda, que ya estaba abierta, se responde cómo has dormido
  await page.getByRole("button", { name: "Entrenar ahora" }).click()
  await page.getByLabel("kg", { exact: true }).fill("40")
  await page.getByRole("button", { name: "Serie hecha" }).click()
  await expect(otra.getByText("Fuerza a medias")).toBeVisible()  // la otra pestaña ya lo sabe
  await otra.getByRole("button", { name: /3 preguntas/ }).click()
  await otra.getByRole("button", { name: "Ajustar hoy" }).click()

  const datos = await page.evaluate(() => JSON.parse(localStorage.getItem("brivel.data")!))
  expect(datos.sets).toHaveLength(1)
  expect(Object.keys(datos.readiness)).toHaveLength(1)
})
