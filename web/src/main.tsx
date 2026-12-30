import { StrictMode } from "react"
import { createRoot } from "react-dom/client"
import { WebApp } from "brivel-shared"
import { abrirAlmacen } from "./almacen"
import { App } from "./App"
import "./styles.css"

const { leer, escribir } = await abrirAlmacen()
const core = new WebApp(leer, escribir)
// Otra pestaña ha guardado: esta parte de lo nuevo, o al guardar borraría lo apuntado en la otra
addEventListener("storage", (e) => { if (e.key === "brivel.data" || e.key === null) core.reload() })
createRoot(document.getElementById("root")!).render(<StrictMode><App core={core} /></StrictMode>)
