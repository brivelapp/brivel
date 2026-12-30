#!/usr/bin/env node
// La prueba de humo contra lo construido en web/dist, servido por wrangler dev con las mismas reglas que Cloudflare
import { spawnSync } from "node:child_process"
import { arrancar } from "../server/test/arrancar.mjs"
const s = await arrancar(8797)
const { status } = spawnSync("node", [new URL("./humo.mjs", import.meta.url).pathname, s.url, ...process.argv.slice(2)], { stdio: "inherit" })
s.parar()
process.exit(status ?? 1)
