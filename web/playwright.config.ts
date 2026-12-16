import { createHash } from "node:crypto"
import { defineConfig } from "@playwright/test"

// Pruebas de navegador sobre la web ya construida (`npm run build`). BASE_URL: una web servida aparte; CHANNEL: un
// navegador del sistema (por ejemplo `chrome`) en vez del Chromium de Playwright.
const external = process.env.BASE_URL
// El puerto sale de la carpeta: con varios worktrees a la vez, cada uno sirve y prueba SU propia web. Con el puerto fijo,
// el segundo reusaba el servidor del primero (`reuseExistingServer`) y probaba la web del otro sin decirlo.
const port = 4100 + (createHash("sha1").update(process.cwd()).digest().readUInt16BE(0) % 400)
export default defineConfig({
  testDir: "e2e",
  timeout: 60_000,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    baseURL: external ?? `http://127.0.0.1:${port}`,
    viewport: { width: 420, height: 900 },  // la web se usa sobre todo en el móvil
    locale: "es-ES",
    channel: process.env.CHANNEL,
    trace: "retain-on-failure",
  },
  // La de rendimiento mide tiempos: va sola, al final, para que las demás no le roben CPU (con ellas a la vez fallaba
  // en local por ruido: Calendario 432 ms con tope 300; sola, ~100 ms)
  projects: [
    { name: "web", testIgnore: /rendimiento\.spec\.ts/ },
    { name: "rendimiento", testMatch: /rendimiento\.spec\.ts/, dependencies: ["web"] },
  ],
  webServer: external ? undefined : { command: `npx vite preview --host 127.0.0.1 --port ${port} --strictPort`, url: `http://127.0.0.1:${port}`, reuseExistingServer: !process.env.CI },
})
