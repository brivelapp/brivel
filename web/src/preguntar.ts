/**
 * Pregunta antes de algo que no se puede deshacer, con la hoja de Brivel y no con la ventana del navegador («brivel.app
 * dice…»), como el diálogo de las apps. Resuelve a `true` solo si se pulsa `accion`; Escape y «Cancelar», a `false`.
 */
export function preguntar(titulo: string, accion: string, texto = ""): Promise<boolean> {
  return new Promise((responder) => {
    const hoja = document.createElement("dialog")
    hoja.className = "sheet"
    hoja.setAttribute("aria-labelledby", "pregunta-titulo")
    const poner = <K extends keyof HTMLElementTagNameMap>(tag: K, clase: string, contenido: string) => {
      const e = document.createElement(tag)
      e.className = clase
      e.textContent = contenido
      return hoja.appendChild(e)
    }
    poner("h2", "", titulo).id = "pregunta-titulo"
    if (texto) poner("p", "muted", texto)
    const si = poner("button", "secondary danger", accion)
    const no = poner("button", "secondary", "Cancelar")
    si.onclick = () => hoja.close("si")
    no.onclick = () => hoja.close()
    hoja.onclose = () => { hoja.remove(); responder(hoja.returnValue === "si") }
    document.body.append(hoja)
    hoja.showModal()
    no.focus()  // lo seguro, primero: un Intro sin querer no borra nada
  })
}
