import { expect, test } from "@playwright/test"
import { readFileSync } from "node:fs"
import { alta } from "./alta"

// Una actividad de Garmin de principio a fin: el relevo la deja cifrada en el buzón (brivel-garmin/src/seal.ts), la web la
// descarga, la abre y la enseña con su recorrido y sus gráficas, igual que un FIT importado a mano y con su atribución.

const b64url = (b: Uint8Array) => Buffer.from(b).toString("base64url")

/** Cifra como el relevo: 0x01 | clave efímera (32) | nonce (12) | AES-256-GCM. */
async function seal(recipient: Uint8Array<ArrayBuffer>, text: string): Promise<Uint8Array> {
  const eph = await crypto.subtle.generateKey({ name: "X25519" }, true, ["deriveBits"]) as CryptoKeyPair
  const epk = new Uint8Array(await crypto.subtle.exportKey("raw", eph.publicKey))
  const pub = await crypto.subtle.importKey("raw", recipient, { name: "X25519" }, false, [])
  const shared = await crypto.subtle.deriveBits({ name: "X25519", public: pub }, eph.privateKey, 256)
  const base = await crypto.subtle.importKey("raw", shared, "HKDF", false, ["deriveKey"])
  const key = await crypto.subtle.deriveKey({ name: "HKDF", hash: "SHA-256", salt: Buffer.concat([epk, recipient]),
    info: new TextEncoder().encode("brivel-garmin-1") }, base, { name: "AES-GCM", length: 256 }, false, ["encrypt"])
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode(text)))
  return Buffer.concat([Uint8Array.of(1), epk, iv, ct])
}

test("una actividad de Garmin llega con su recorrido, sus gráficas y su atribución, y no sale dos veces", async ({ page }) => {
  const errors: string[] = []
  page.on("pageerror", (e) => errors.push(String(e)))
  await alta(page, "2026-11-21T20:00:00")
  const keys = await crypto.subtle.generateKey({ name: "X25519" }, true, ["deriveBits"]) as CryptoKeyPair
  const publicKey = new Uint8Array(await crypto.subtle.exportKey("raw", keys.publicKey))
  const privateKey = new Uint8Array(await crypto.subtle.exportKey("pkcs8", keys.privateKey)).slice(-32)

  const fit = readFileSync(new URL("./fixtures/salida.fit", import.meta.url))
  expect(fit.length % 3, "el caso que importa: un fichero cuyo base64 llevaría relleno").not.toBe(0)
  const id = "garmin-777"
  const device = "Forerunner 965"
  // El resumen y el fichero llegan en envíos distintos, como los manda Garmin
  const envios = [
    { v: 1, days: [], workouts: [{ id, sport: "cycling", start: "2026-11-14T09:00:00", minutes: 30, device }] },
    { v: 1, days: [], workouts: [], files: [{ id, kind: "FIT", bytes: b64url(fit), device }] },
  ]
  const items = await Promise.all(envios.map(async (e, i) => ({ id: i + 1, data: b64url(await seal(publicKey, JSON.stringify(e))) })))
  let borrado = 0
  await page.route("**/api/garmin/**", (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith("/inbox/ack")) { borrado = route.request().postDataJSON().upTo; return route.fulfill({ status: 204 }) }
    if (path.endsWith("/inbox")) return route.fulfill({ json: { items: items.filter((i) => i.id > borrado), more: false } })
    return route.fulfill({ status: 404 })
  })
  await page.evaluate((link) => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    localStorage.setItem("brivel.data", JSON.stringify({ ...data, garminLink: link }))
  }, { privateKey: b64url(privateKey), publicKey: b64url(publicKey), token: "buzon", since: "2026-11-01" })
  // Sin el permiso de la política vigente no se descarga nada; al aceptarlo en su tarjeta, entra lo que esperaba
  await page.goto("/perfil/ajustes/garmin")
  await expect(page.getByRole("heading", { name: "Garmin en pausa" })).toBeVisible()
  if (process.env.CAPTURAS) for (const width of [320, 1280]) {
    await page.setViewportSize({ width, height: 900 })
    await page.screenshot({ path: `${process.env.CAPTURAS}/garmin-pausa-${width}.png` })
  }
  expect(borrado).toBe(0)
  await page.getByRole("button", { name: "Acepto y sigo con Garmin" }).click()
  await expect.poll(() => borrado).toBe(2)
  await expect(page.getByRole("heading", { name: "Garmin en pausa" })).toHaveCount(0)

  await page.goto("/entrenar/actividades")
  const filas = page.getByRole("button", { name: /Garmin Forerunner 965|Salida|Bici/ })
  await expect(filas).toHaveCount(1)
  await page.goto(`/entrenar/actividades/${id}`)
  await expect(page.getByText(/· Garmin Forerunner 965$/)).toBeVisible()  // la atribución, bajo el título
  await expect(page.locator(".track")).toBeVisible()
  await expect(page.locator(".chart").first()).toBeVisible()
  await expect(page.getByText("Importada de un archivo")).toHaveCount(0)
  if (process.env.CAPTURAS) for (const width of [390, 1280]) {
    await page.setViewportSize({ width, height: 900 })
    await page.screenshot({ path: `${process.env.CAPTURAS}/garmin-actividad-${width}.png`, fullPage: true })
  }
  expect(errors).toEqual([])
})
