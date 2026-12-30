import AxeBuilder from "@axe-core/playwright"
import { expect, test } from "@playwright/test"
import { alta } from "./alta"
import { ANTES, DESPUES, HOJAS } from "./mapa"

// Cada pantalla del mapa contra WCAG 2.2 AA con axe: nombres para el lector de pantalla, contraste, encabezados y papeles.
// En claro y en oscuro, que tienen colores distintos.
for (const colorScheme of ["light", "dark"] as const) {
  test(`cada pantalla cumple WCAG 2.2 AA (${colorScheme === "light" ? "claro" : "oscuro"})`, async ({ page }) => {
    test.setTimeout(240_000)
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" })
    await page.setViewportSize({ width: 375, height: 800 })
    const fallos: string[] = []
    const mirar = async (id: string) => {
      await page.waitForFunction(() => !document.documentElement.dataset.transicion)
      const { violations } = await new AxeBuilder({ page }).exclude(".track-toca")  // un dibujo que también se pulsa: su «texto» son las marcas de kilómetro
        .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa", "best-practice"])
        // El tamaño lo mira verificar.spec.ts (44 px); aquí, lo tapado por la barra de acción, que se despeja al desplazar.
        // El orden de los títulos no es de WCAG: las teselas llevan h3 justo debajo del h1
        .disableRules(["target-size", "heading-order"]).analyze()
      for (const v of violations) for (const n of v.nodes) fallos.push(`${id}: ${v.id}: ${n.target.join(" ")} — ${n.any[0]?.message ?? v.help}`)
    }
    for (const p of ANTES) { await page.goto("/"); await p.llegar(page); await mirar(p.id) }
    await alta(page)
    for (const p of [...DESPUES, ...HOJAS]) { await page.reload(); await p.llegar(page); await mirar(p.id) }
    expect(fallos).toEqual([])
  })
}
