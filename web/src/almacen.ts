// Lo que ocupa mucho y no hace falta para pintar (la base de la sincronización y las series de cada actividad), en
// IndexedDB: localStorage admite unos 5 MB y con ellas se llenaba a los 3 o 4 años de uso. El núcleo lee y escribe al
// momento sobre una copia en memoria; el disco va detrás. Los datos de la app siguen en localStorage, que guarda al instante.
const esGrande = (clave: string) => clave === "brivel.sync" || clave.startsWith("brivel.activity.")

function abrir(): Promise<IDBDatabase> {
  return new Promise((ok, mal) => {
    const o = indexedDB.open("brivel-datos", 1)
    o.onupgradeneeded = () => o.result.createObjectStore("grandes")
    o.onsuccess = () => ok(o.result)
    o.onerror = () => mal(o.error)
    setTimeout(() => mal(new Error("IndexedDB no responde")), 3000)
  })
}

const hecho = (tx: IDBTransaction) => new Promise<void>((ok, mal) => { tx.oncomplete = () => ok(); tx.onerror = tx.onabort = () => mal(tx.error) })

/** Abre el almacén con todo en memoria y se trae de localStorage lo que quede allí de antes. */
export async function abrirAlmacen() {
  const memoria = new Map<string, string>()
  const db = await abrir().catch(() => null)  // sin IndexedDB (algún modo privado), localStorage como siempre
  if (!db) return { leer: (k: string) => localStorage.getItem(k), escribir: enLocal }

  const tx = db.transaction("grandes")
  const [claves, valores] = [tx.objectStore("grandes").getAllKeys(), tx.objectStore("grandes").getAll()]
  await hecho(tx)
  claves.result.forEach((k, i) => memoria.set(String(k), valores.result[i]))

  // Las demás pestañas se enteran de lo que escribe esta
  const canal = new BroadcastChannel("brivel-grandes")
  const poner = (k: string, v: string | null) => { if (v == null) memoria.delete(k); else memoria.set(k, v) }
  canal.onmessage = (m: MessageEvent<[string, string | null]>) => poner(...m.data)
  const guardar = (k: string, v: string | null) => {
    const w = db.transaction("grandes", "readwrite")
    if (v == null) w.objectStore("grandes").delete(k)
    else w.objectStore("grandes").put(v, k)
    return hecho(w)
  }

  for (const k of Object.keys(localStorage).filter(esGrande)) {
    const v = localStorage.getItem(k)!
    if (!memoria.has(k)) poner(k, v)
    await guardar(k, memoria.get(k)!).then(() => localStorage.removeItem(k), () => {})  // si no se pudo, sigue donde estaba
  }
  return {
    leer: (k: string) => (esGrande(k) ? memoria.get(k) ?? null : localStorage.getItem(k)),
    escribir: (k: string, v?: string | null) => {
      if (!esGrande(k)) return enLocal(k, v)
      poner(k, v ?? null)
      canal.postMessage([k, v ?? null])
      guardar(k, v ?? null).catch(() => {})  // disco lleno: se pierden unas gráficas o se vuelve a juntar todo al sincronizar
    },
  }
}

function enLocal(k: string, v?: string | null) {
  if (v == null) return localStorage.removeItem(k)
  try { localStorage.setItem(k, v) } catch (e) { if (!esGrande(k)) throw e }
}
