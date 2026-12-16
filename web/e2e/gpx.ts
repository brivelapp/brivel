// Un GPX sintético para las pruebas: sale hacia el norte, acelera y sube el pulso (así el recorrido tiene colores y
// kilómetros). Las horas van en UTC a mediodía-ish para que el día local sea el mismo en cualquier zona horaria.

/** `tipo`: running o cycling. `inicio`: AAAA-MM-DDTHH:MM:SSZ. Un punto cada 10 s; velocidad de `desde` a `hasta` m/s. */
export function gpx(tipo: "running" | "cycling", inicio: string, minutos: number, desde = 2.5, hasta = 4.5): Buffer {
  const n = Math.round((minutos * 60) / 10)
  const t0 = Date.parse(inicio)
  let metros = 0
  const puntos = Array.from({ length: n + 1 }, (_, i) => {
    const v = desde + ((hasta - desde) * i) / n
    if (i > 0) metros += v * 10
    const hr = Math.round(120 + (50 * i) / n)
    return `<trkpt lat="${(38.5 + metros / 111195).toFixed(6)}" lon="${(-0.1 + 0.0004 * Math.sin(i / 12)).toFixed(6)}"><ele>${(50 + 5 * Math.sin(i / 20)).toFixed(1)}</ele>` +
      `<time>${new Date(t0 + i * 10000).toISOString().replace(".000", "")}</time>` +
      `<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>${hr}</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>`
  })
  return Buffer.from(`<?xml version="1.0" encoding="UTF-8"?><gpx version="1.1" creator="Brivel pruebas" xmlns="http://www.topografix.com/GPX/1/1" ` +
    `xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1"><trk><type>${tipo}</type><trkseg>${puntos.join("")}</trkseg></trk></gpx>`)
}
