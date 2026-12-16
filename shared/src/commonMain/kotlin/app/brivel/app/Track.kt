package app.brivel.app

// El recorrido de una actividad, sin mapa de fondo (AC-3, decisión B del 2026-12-16): lo que las apps solo pintan. El
// núcleo da el dibujo, el color por ritmo o por pulso con su leyenda, el inicio y el fin, las marcas de kilómetro, la
// escala y el cursor (las lecturas), para que web, Android e iOS lo pinten igual sin recalcular nada. Nada de esto pide
// imágenes a ningún servidor.

import app.brivel.engine.pyRound
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** La parte del cuadrado de lado 1 que se enseña: el dibujo de una ruta recta no ocupa un cuadrado entero. */
@Serializable
data class Box(val x: Double, val y: Double, val w: Double, val h: Double)

/** Un trozo del recorrido de un solo color. `zone` es un color de zona de siempre (Z1…Z6): no hay colores nuevos. */
@Serializable
data class TrackRun(val zone: String, val points: List<XY>)

@Serializable
data class LegendStop(val zone: String, val text: String)

/** El recorrido pintado por `key` («pace» o «hr»); `legend` va de lo bajo a lo alto, y el color nunca es el único canal. */
@Serializable
data class TrackColoring(val key: String, val label: String, val runs: List<TrackRun>, val legend: List<LegendStop>)

@Serializable
data class TrackMark(val km: Int, val at: XY)

/**
 * Lo que dice un punto de la actividad, para el cursor del recorrido y de las gráficas. `x`: su sitio en las gráficas
 * (tiempo, de 0 a 1); `at`: su sitio en el recorrido (null sin GPS); `label`: todo dicho con palabras, para el lector.
 */
@Serializable
data class Reading(val x: Double, val time: String, val label: String, val at: XY? = null, val km: String = "",
                   val speed: String = "", val hr: String = "", val altitude: String = "")

/** `markEvery`: kilómetros entre marcas (0 si no hay). `scaleLength`: lo que mide la barra de escala, en lado del cuadrado. */
@Serializable
data class TrackView(val box: Box, val start: XY, val end: XY, val markEvery: Int, val marks: List<TrackMark>,
                     val scaleLength: Double, val scaleLabel: String, val colorings: List<TrackColoring>)

private const val BINS = 5  // Z1…Z5, de lo más bajo a lo más alto
private const val BOX_PAD = 0.16  // aire para el número de la última marca y el trazo grueso
private const val BOX_MIN_RATIO = 0.4
private const val METERS_PER_DEGREE = 111195.0
private const val MIN_VARIATION = 0.05  // una serie que varía menos del 5 % de su media no se colorea: sería inventar contraste
private const val MIN_POINTS_FOR_COLOR = 10

internal class Projected(val points: List<XY>, val index: List<Int>, val sideMeters: Double)

/** El recorrido dentro del cuadrado, con el norte arriba y sin deformar (un grado de longitud mide cos(latitud) del de latitud). */
internal fun project(detail: ActivityDetail): Projected? {
    val index = detail.lat.indices.filter { detail.lat[it] != null && detail.lon.getOrNull(it) != null }
    if (index.size < 2) return null
    val lat = index.map { detail.lat[it]!! }
    val lon = index.map { detail.lon[it]!! }
    val k = cos(lat.average() * PI / 180)
    val xs = lon.map { it * k }
    val ys = lat.map { -it }
    val side = max(xs.max() - xs.min(), ys.max() - ys.min()).takeIf { it > 0 } ?: return null
    val (dx, dy) = (side - (xs.max() - xs.min())) / 2 to (side - (ys.max() - ys.min())) / 2
    val points = xs.indices.map { XY(round4((xs[it] - xs.min() + dx) / side), round4((ys[it] - ys.min() + dy) / side)) }
    return Projected(points, index, side * METERS_PER_DEGREE)
}

private fun round4(x: Double) = kotlin.math.round(x * 10000) / 10000

private fun box(points: List<XY>): Box {
    val (spanX, spanY) = (points.maxOf { it.x } - points.minOf { it.x }) to (points.maxOf { it.y } - points.minOf { it.y })
    val w = max(spanX, spanY) + BOX_PAD
    val h = if (spanX >= spanY) min(w, max(spanY + BOX_PAD, BOX_MIN_RATIO * w)) else w  // como mucho, un cuadrado
    val (cx, cy) = (points.maxOf { it.x } + points.minOf { it.x }) / 2 to (points.maxOf { it.y } + points.minOf { it.y }) / 2
    return Box(round4(cx - w / 2), round4(cy - h / 2), round4(w), round4(h))
}

/** Metros recorridos hasta cada punto de la serie: con el GPS, o sumando la velocidad. Se ajusta al total del archivo. */
internal fun distances(d: ActivityDetail, meters: Double?): List<Double?> {
    val n = d.seconds.size
    val out = ArrayList<Double?>(n)
    var total = 0.0
    var prev = -1
    for (i in 0 until n) {
        val (la, lo) = d.lat.getOrNull(i) to d.lon.getOrNull(i)
        if (la != null && lo != null) {
            if (prev >= 0) total += metersBetween(d.lat[prev]!!, d.lon[prev]!!, la, lo)
            prev = i
        } else if (d.lat.isEmpty() && i + 1 < n) total += (d.speed.getOrNull(i) ?: 0.0) * (d.seconds[i + 1] - d.seconds[i])
        out += total
    }
    if (total <= 0) return List(n) { null }
    val k = meters?.takeIf { it > 0 }?.let { it / total } ?: 1.0
    return out.map { it!! * k }
}

private fun niceMeters(max: Double): Double {
    val e = 10.0.pow(floor(log10(max)))
    return listOf(5.0, 2.0, 1.0).map { it * e }.first { it <= max }
}

private fun smooth(v: List<Double?>): List<Double?> = v.indices.map { i ->
    if (v[i] == null) null else (max(0, i - 2)..min(v.size - 1, i + 2)).mapNotNull { v[it] }.average()
}

/** Los trozos de un solo color: una línea por cambio de color, no por punto (las apps no pintan 300 segmentos sueltos). */
private fun runs(p: Projected, zoneAt: List<String?>): List<TrackRun> {
    val known = p.index.map { zoneAt[it] }
    val first = known.firstOrNull { it != null } ?: return emptyList()
    var last = first
    val zones = known.map { z -> (z ?: last).also { last = it } }
    val out = mutableListOf<TrackRun>()
    var points = mutableListOf(p.points[0])
    for (j in 1 until p.points.size) {
        points += p.points[j]
        if (j == p.points.size - 1 || zones[j] != zones[j - 1]) {
            if (points.size > 1) out += TrackRun(zones[j - 1], points)
            points = mutableListOf(p.points[j])
        }
    }
    return out
}

/** Por tramos de igual ancho entre el percentil 5 y el 95 de la propia actividad: un valor suelto no estira la escala. */
private fun binned(key: String, label: String, values: List<Double?>, p: Projected, low: String, high: String,
                   text: (Double) -> String): TrackColoring? {
    val known = values.filterNotNull().filter { it > 0 }.sorted()
    if (known.size < MIN_POINTS_FOR_COLOR) return null
    val (lo, hi) = known[(known.size * 0.05).toInt()] to known[min(known.size - 1, (known.size * 0.95).toInt())]
    if (hi - lo < MIN_VARIATION * known.average()) return null
    val step = (hi - lo) / BINS
    val edges = List(BINS - 1) { lo + step * (it + 1) }  // los límites entre un color y el siguiente
    val zoneAt = values.map { v -> v?.takeIf { it > 0 }?.let { "Z${edges.count { e -> it >= e } + 1}" } }
    val legend = List(BINS) { i ->
        LegendStop("Z${i + 1}", when (i) {
            0 -> "$low ${text(edges.first())}"
            BINS - 1 -> "$high ${text(edges.last())}"
            else -> "${text(edges[i - 1])} a ${text(edges[i])}"
        })
    }
    return TrackColoring(key, label, runs(p, zoneAt).takeIf { it.isNotEmpty() } ?: return null, legend)
}

private fun hrColoring(d: ActivityDetail, p: Projected, bounds: List<Double>): TrackColoring? {
    if (d.hr.size != d.seconds.size) return null
    val hr = smooth(d.hr)
    if (bounds.size < BINS) {
        return binned("hr", "Pulso", hr, p, "Menos de", "Más de") { unitText("${pyRound(it)}", "ppm") }
    }
    val zoneAt = hr.map { v -> v?.let { "Z${min(bounds.count { b -> it > b } + 1, HR_ZONE_NAMES.size)}" } }
    val runs = runs(p, zoneAt).takeIf { it.isNotEmpty() } ?: return null
    val present = runs.map { it.zone }.toSet()
    return TrackColoring("hr", "Pulso", runs, HR_ZONE_NAMES.filterKeys { it in present }.map { (z, name) -> LegendStop(z, "$name · $z") })
}

/** Lo que dicen las lecturas del cursor: una por punto de la serie con algún dato, la misma lista para el recorrido y las gráficas. */
internal fun readings(sport: String, d: ActivityDetail, meters: Double?, p: Projected?): List<Reading> {
    val total = d.seconds.lastOrNull()?.takeIf { it > 0 } ?: return emptyList()
    val dist = distances(d, meters)
    val at = p?.index?.withIndex()?.associate { (j, i) -> i to p.points[j] } ?: emptyMap()
    return d.seconds.indices.mapNotNull { i ->
        val (hr, speed, alt) = Triple(d.hr.getOrNull(i), d.speed.getOrNull(i), d.altitude.getOrNull(i))
        if (hr == null && speed == null && alt == null && at[i] == null) return@mapNotNull null
        val time = raceTime(d.seconds[i] / 60)
        val parts = listOf(dist[i]?.let { km(it) } ?: "", speed?.takeIf { it > 0 }?.let { speedText(sport, it) } ?: "",
            hr?.let { unitText("${pyRound(it)}", "ppm") } ?: "", alt?.let { unitText("${pyRound(it)}", "m") } ?: "")
        Reading(round4(d.seconds[i] / total), time, listOf("Tiempo $time").plus(parts).filter { it.isNotEmpty() }.joinToString(", "),
            at[i], parts[0], parts[1], parts[2], parts[3])
    }
}

internal fun trackView(sport: String, d: ActivityDetail, meters: Double?, bounds: List<Double>): TrackView? {
    val p = project(d) ?: return null
    val box = box(p.points)
    val dist = distances(d, meters)
    val along = p.index.map { dist[it] ?: 0.0 }
    val total = along.last()
    val every = when { total <= 15_000 -> 1; total <= 50_000 -> 5; else -> 10 }
    val marks = generateSequence(every) { it + every }.takeWhile { it * 1000.0 <= total }.map { km ->
        val j = along.indexOfFirst { it >= km * 1000.0 }.coerceAtLeast(1)
        val span = along[j] - along[j - 1]
        val f = if (span > 0) ((km * 1000.0 - along[j - 1]) / span).coerceIn(0.0, 1.0) else 1.0
        val (a, b) = p.points[j - 1] to p.points[j]
        TrackMark(km, XY(round4(a.x + (b.x - a.x) * f), round4(a.y + (b.y - a.y) * f)))
    }.toList()
    val scale = niceMeters(0.3 * box.w * p.sideMeters)
    val colorings = listOfNotNull(
        binned("pace", if (sport == "cycling") "Velocidad" else "Ritmo", smooth(d.speed.takeIf { it.size == d.seconds.size } ?: emptyList()), p,
            if (sport == "cycling") "Menos de" else "Más lento que", if (sport == "cycling") "Más de" else "Más rápido que") { speedText(sport, it) },
        hrColoring(d, p, bounds),
    )
    return TrackView(box, p.points.first(), p.points.last(), if (marks.isEmpty()) 0 else every, marks,
        round4(scale / p.sideMeters), if (scale >= 1000) unitText(pyRound(scale / 1000).toString(), "km") else unitText(pyRound(scale).toString(), "m"), colorings)
}
