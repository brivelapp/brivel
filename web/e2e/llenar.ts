import { expect, type Page } from "@playwright/test"

/** Rellena la cuenta del alta con un año de datos, relativos al día del reloj fijado (como 00-preparar.spec.ts de R10w). */
export async function llenar(page: Page) {
  await page.getByRole("navigation", { name: "Secciones" }).getByRole("button", { name: "Entrenar" }).click()
  await page.getByRole("button", { name: /^Actividades/ }).click()
  await page.getByLabel("Archivo de actividad").setInputFiles("e2e/fixtures/salida.fit")  // la base de las 120 actividades
  // Con un solo archivo, el detalle se abre solo, y desde AC-1 es una pantalla con su ruta, no un diálogo
  await expect(page.getByRole("heading", { level: 1, name: "Bici", exact: true })).toBeVisible()
  await page.getByRole("button", { name: "Volver" }).click()  // la cabecera del detalle vuelve a Actividades
  await page.evaluate(() => {
    const data = JSON.parse(localStorage.getItem("brivel.data")!)
    const hoy = new Date(); hoy.setHours(12, 0, 0, 0)
    const dia = (n: number) => { const d = new Date(hoy); d.setDate(d.getDate() - n); return d.toISOString().slice(0, 10) }
    const ruido = (i: number, a: number) => Math.sin(i * 12.9898) * a
    const days = [...Array(365)].map((_, k) => ({
      date: dia(364 - k), sleepMinutes: 420 + ruido(k, 50), hrv: 55 + ruido(k + 1, 10), restingHr: 54 + ruido(k + 2, 4),
      weightKg: 76 - k / 120 + ruido(k + 3, 0.6), steps: 9000 + ruido(k + 4, 3000), vo2max: 48 + k / 200,
      deepSleepMinutes: 80 + ruido(k + 5, 15), remSleepMinutes: 95 + ruido(k + 6, 20), spo2: 96 + ruido(k + 7, 1.5),
      respiratoryRate: 14 + ruido(k + 8, 1), bodyFat: 18 - k / 200, stress: 30 + ruido(k + 9, 10),
    }))
    const workouts = [...Array(180)].map((_, k) => ({ id: `w${k}`, sport: k % 3 ? "running" : "cycling", start: `${dia(k * 2)}T07:30:00`,
      minutes: 45 + (k % 4) * 10, avgHr: 145 + ruido(k, 8), maxHr: 172, zoneSeconds: [600, 1200, 600, 200, 50], distanceMeters: k % 3 ? 9000 : 25000 }))
    data.health = { source: "Health Connect", days, workouts, syncedAt: dia(0) }
    const ejercicios = ["Sentadilla con barra", "Press de banca con mancuernas", "Peso muerto rumano", "Press militar con mancuernas", "Dominadas o negativas"]
    const sets: unknown[] = []
    for (let s = 0; s < 26; s++) for (const d of [1, 3, 5]) for (const [j, ex] of ejercicios.entries()) for (let n = 1; n <= 4; n++)
      sets.push({ date: dia(s * 7 + d), exercise: ex, set: n, weightKg: ex.startsWith("Dominadas") ? null : 40 + j * 5 + (26 - s), reps: 8 + (n % 2), rir: 2 })
    data.sets = sets
    data.measurements = [...Array(52)].flatMap((_, k) => [{ date: dia(k * 7), kind: "weight", value: 76 - k / 20 }, { date: dia(k * 7), kind: "waist", value: 84 + k / 30 }])
    data.manualDone = [...Array(90)].map((_, k) => ({ date: dia(k), sport: k % 2 ? "running" : "strength" }))
    const base = data.activities[0]
    data.activities = [...Array(120)].map((_, k) => ({ ...base, id: `${base.id}-${k}`, start: `${dia(k * 3)}T${base.start.slice(11)}` }))
    localStorage.setItem("brivel.data", JSON.stringify(data))
  })
  await page.reload()
  await expect(page.getByRole("navigation", { name: "Secciones" })).toBeVisible()
}
