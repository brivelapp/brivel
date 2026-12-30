import { expect, test } from "@playwright/test"
import { alta } from "./alta"

// Lo grande vive en IndexedDB (src/almacen.ts): con la base de la sincronización y las series de cada actividad,
// localStorage (unos 5 MB) se llenaba a los 3 o 4 años de uso y dejaba de guardar.
const grandes = (claves: string[]) => new Promise<unknown[]>((ok) => {
  const o = indexedDB.open("brivel-datos", 1)
  o.onsuccess = () => { const s = o.result.transaction("grandes").objectStore("grandes"); Promise.all(claves.map((k) => new Promise((r) => { const g = s.get(k); g.onsuccess = () => r(g.result ?? null) }))).then(ok) }
})

test("lo guardado antes en localStorage pasa a IndexedDB y sigue ahí al recargar", async ({ page }) => {
  await alta(page)
  await page.evaluate(() => { localStorage.setItem("brivel.sync", "base"); localStorage.setItem("brivel.activity.x", "series") })
  for (let i = 0; i < 2; i++) {
    await page.reload()
    await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()
    expect(await page.evaluate(() => Object.keys(localStorage).filter((k) => /sync$|activity/.test(k)))).toEqual([])
    expect(await page.evaluate(grandes, ["brivel.sync", "brivel.activity.x"])).toEqual(["base", "series"])
  }
})

test("con diez años de entrenos se sigue guardando", async ({ page }) => {
  await alta(page)
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    data.sets = Array.from({ length: 156 * 10 * 20 }, (_, i) => ({ date: new Date(Date.UTC(2016, 10, 16) + Math.floor(i / 20) * 2.34 * 864e5).toISOString().slice(0, 10),
      exercise: `Press de banca con mancuernas ${i % 5}`, set: i % 4 + 1, weightKg: 42.5, reps: 9, rir: 2, kind: null }))
    localStorage.setItem("brivel.data", JSON.stringify(data))
    localStorage.setItem("brivel.sync", "x".repeat(500_000))
  })
  await page.reload()
  await page.getByRole("button", { name: /3 preguntas/ }).click()
  await page.getByRole("button", { name: "Ajustar hoy" }).click()
  await expect.poll(() => page.evaluate(() => Object.keys(JSON.parse(localStorage.getItem("brivel.data")!).readiness).length)).toBe(1)
})

test("unos datos que no se pueden leer se apartan, se avisa y se puede guardar la copia", async ({ page }) => {
  await alta(page)
  const roto = await page.evaluate(() => {
    const r = localStorage.getItem("brivel.data")!.replace('"manualDone":[', '"manualDone":[{"date":7}')
    localStorage.setItem("brivel.data", r)
    return r
  })
  await page.reload()
  await expect(page.getByRole("heading", { level: 1, name: "Hoy" })).toBeVisible()  // el perfil y el plan siguen
  const aviso = page.getByRole("region", { name: "Datos sin leer" })
  await expect(aviso).toBeVisible()
  const bajada = page.waitForEvent("download")
  await aviso.getByRole("button", { name: "Guardar una copia" }).click()
  const texto = await (await bajada).createReadStream().then(async (s) => { let t = ""; for await (const c of s) t += c; return t })
  expect(texto).toBe(roto)
  await aviso.getByRole("button", { name: "Descartar" }).click()
  await expect(aviso).toHaveCount(0)
})
