package app.brivel.app

// Actividades propias (docs/VISION.md §9, bloques B y G): las que el usuario importa de un archivo FIT o graba con el GPS
// del móvil. El resumen (con vueltas, zonas y mejores marcas por duración) va en AppData y se sincroniza; las series y el
// recorrido se guardan aparte, solo en el dispositivo que las importó o grabó: el recorrido no sale de él.

import app.brivel.engine.fmt
import app.brivel.engine.pyRound
import app.brivel.intervals.HEALTH_ACTIVITY_SPORTS
import app.brivel.intervals.num
import app.brivel.intervals.nums
import app.brivel.intervals.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class Lap(val seconds: Double, val meters: Double? = null, val avgHr: Double? = null, val avgPower: Double? = null)

/**
 * El resumen de una actividad propia. `seconds`: tiempo en marcha. `power` y `speed`: la mejor media de potencia (W, bici)
 * y de velocidad (m/s, carrera) en cada duración de BEST_SECONDS, calculadas al importar con el registro completo.
 */
@Serializable
data class OwnActivity(
    val id: String,
    val sport: String,  // como Workout: walking / running / cycling / swimming_pool / strength / other
    val start: String,  // AAAA-MM-DDTHH:MM:SS, hora local
    val seconds: Double,
    val meters: Double? = null,
    val avgHr: Double? = null,
    val maxHr: Double? = null,
    val ascent: Double? = null,
    val avgPower: Double? = null,
    val zoneSeconds: List<Double>? = null,
    val power: Map<Int, Double> = emptyMap(),
    val speed: Map<Int, Double> = emptyMap(),
    val laps: List<Lap> = emptyList(),
    val source: String = "fit",  // fit, gpx o tcx (archivo importado) o gps (grabada con el móvil)
)

/** Las series de una actividad, reducidas a DETAIL_POINTS puntos; una lista vacía es un canal que no se midió. */
@Serializable
data class ActivityDetail(
    val seconds: List<Double>,  // segundos desde el inicio de cada punto
    val hr: List<Double?> = emptyList(),
    val speed: List<Double?> = emptyList(),
    val altitude: List<Double?> = emptyList(),
    val power: List<Double?> = emptyList(),
    val lat: List<Double?> = emptyList(),
    val lon: List<Double?> = emptyList(),
)

internal const val OWN_ID = "own-"
internal const val DETAIL_KEY = "brivel.activity."  // + id: las series, fuera de AppData (no se sincronizan)

/** Duraciones de las curvas de potencia y de ritmo, en segundos. */
val BEST_SECONDS = listOf(5, 15, 30, 60, 120, 300, 600, 1200, 1800, 3600)
private const val PAUSE_S = 10  // un hueco mayor entre dos puntos es una pausa [Inferencia]
private const val DETAIL_POINTS = 300
private const val MAX_LAPS = 30
private const val CLIMB_M = 3.0  // el desnivel solo suma subidas de 3 m o más: el ruido del GPS no cuenta [Inferencia]

fun OwnActivity.workout() = Workout(id, sport, start, seconds / 60, avgHr, maxHr, zoneSeconds, meters)

/** Metros entre dos puntos (haversine, radio medio de la Tierra 6.371 km). */
internal fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val rad = PI / 180
    val a = sin((lat2 - lat1) * rad / 2).pow(2) + cos(lat1 * rad) * cos(lat2 * rad) * sin((lon2 - lon1) * rad / 2).pow(2)
    return 2 * 6371000.0 * asin(sqrt(a))
}

private fun round(x: Double, decimals: Int): Double = 10.0.pow(decimals).let { round(x * it) / it }

/** Rellena lo que el archivo no trae: la distancia con el GPS y la velocidad con la distancia. */
private fun normalized(samples: List<FitSample>): List<FitSample> {
    var out = samples
    if (out.none { it.distance != null } && out.any { it.lat != null }) {
        var total = 0.0
        var last: FitSample? = null
        out = out.map { s ->
            if (s.lat != null && s.lon != null) {
                last?.let { total += metersBetween(it.lat!!, it.lon!!, s.lat, s.lon) }
                last = s
            }
            FitSample(s.time, s.lat, s.lon, s.altitude, s.hr, total, s.speed, s.power)
        }
    }
    if (out.none { it.speed != null } && out.any { it.distance != null }) {
        out = out.mapIndexed { i, s ->
            val prev = out.getOrNull(i - 1)
            val dt = if (prev == null) 0 else s.time - prev.time
            val speed = if (prev?.distance != null && s.distance != null && dt in 1..PAUSE_S) (s.distance - prev.distance) / dt else null
            FitSample(s.time, s.lat, s.lon, s.altitude, s.hr, s.distance, speed, s.power)
        }
    }
    return out
}

/** Un valor por segundo en marcha: cada punto vale hasta el siguiente; las pausas no cuentan. null si nunca hay dato. */
private fun perSecond(samples: List<FitSample>, value: (FitSample) -> Double?): List<Double>? {
    val out = ArrayList<Double>()
    var any = false
    for (i in 0 until samples.size - 1) {
        val dt = (samples[i + 1].time - samples[i].time).toInt()
        if (dt !in 1..PAUSE_S) continue
        val v = value(samples[i])
        if (v != null) any = true
        repeat(dt) { out += v ?: 0.0 }
    }
    return out.takeIf { any }
}

/** La mejor media en cada duración (media máxima), con sumas acumuladas. */
internal fun meanMax(values: List<Double>, durations: List<Int>): Map<Int, Double> {
    val sums = DoubleArray(values.size + 1)
    for (i in values.indices) sums[i + 1] = sums[i] + values[i]
    return durations.filter { it <= values.size }.associateWith { d -> round((d..values.size).maxOf { sums[it] - sums[it - d] } / d, 2) }
}

private fun zoneSeconds(samples: List<FitSample>, bounds: List<Double>): List<Double>? {
    val zones = DoubleArray(bounds.size + 1)
    for (i in 0 until samples.size - 1) {
        val hr = samples[i].hr ?: continue
        val dt = samples[i + 1].time - samples[i].time
        if (dt in 1..PAUSE_S) zones[bounds.count { hr > it }] += dt.toDouble()
    }
    return zones.toList().takeIf { it.sum() > 0 }
}

private fun ascent(samples: List<FitSample>): Double? {
    var ref = samples.firstNotNullOfOrNull { it.altitude } ?: return null
    var up = 0.0
    for (s in samples) {
        val a = s.altitude ?: continue
        if (a - ref >= CLIMB_M) up += a - ref
        if (kotlin.math.abs(a - ref) >= CLIMB_M) ref = a
    }
    return up
}

/** Vueltas automáticas cada `every` metros cuando el archivo no trae ninguna (lo grabado con el móvil). */
private fun autoLaps(samples: List<FitSample>, every: Double): List<Lap> {
    val laps = mutableListOf<Lap>()
    var seconds = 0.0
    var from = samples.firstOrNull()?.distance ?: return laps
    val hrs = mutableListOf<Double>()
    fun close(to: Double) {
        if (seconds > 0) laps += Lap(seconds, round(to - from, 1), hrs.takeIf { it.isNotEmpty() }?.average()?.let { round(it, 0) })
        seconds = 0.0; from = to; hrs.clear()
    }
    for (i in 1 until samples.size) {
        val dt = samples[i].time - samples[i - 1].time
        if (dt in 1..PAUSE_S) seconds += dt
        samples[i].hr?.let { hrs += it }
        val d = samples[i].distance ?: continue
        if (d - from >= every) close(d)
    }
    samples.lastOrNull { it.distance != null }?.distance?.let { if (it - from > 0) close(it) }
    return laps
}

private fun detail(samples: List<FitSample>): ActivityDetail? {
    if (samples.size < 2) return null
    val size = min(samples.size, DETAIL_POINTS)
    // Los grupos van por tiempo y no por número de muestras: si no, una pausa larga con pocas muestras se comprime y
    // los minutos en marcha se estiran (UX-R07-016). Los grupos vacíos se quedan: son el hueco de la pausa
    val t0 = samples.first().time
    val span = (samples.last().time - t0).takeIf { it > 0 } ?: return null
    val groups = List(size) { mutableListOf<FitSample>() }
    for (s in samples) groups[min(((s.time - t0) * size / span).toInt(), size - 1)] += s
    fun channel(decimals: Int, value: (FitSample) -> Double?): List<Double?> =
        groups.map { g -> g.mapNotNull(value).takeIf { it.isNotEmpty() }?.average()?.let { round(it, decimals) } }
            .takeIf { c -> c.any { it != null } } ?: emptyList()
    return ActivityDetail(List(size) { (span * it / size).toDouble() }, channel(0) { it.hr }, channel(2) { it.speed },
        channel(1) { it.altitude }, channel(0) { it.power }, channel(5) { it.lat }, channel(5) { it.lon })
}

/**
 * El resumen y las series de una actividad a partir de su registro. `bounds`: los límites de las zonas de FC del
 * usuario (heartRateZoneBounds). Lo que el reloj ya resumió (tiempo, distancia, medias) manda sobre lo calculado aquí.
 */
internal fun buildActivity(file: FitFile, startLocal: String, bounds: List<Double>, source: String): Pair<OwnActivity, ActivityDetail?> {
    // En orden: un reloj que ajusta la hora al coger GPS deja puntos que van hacia atrás
    val samples = normalized(file.samples.sortedBy { it.time })
    val moving = samples.zipWithNext { a, b -> b.time - a.time }.filter { it in 1..PAUSE_S }.sum().toDouble()
    val seconds = file.seconds ?: moving
    require(seconds > 0) { "La actividad no tiene duración" }
    val hrs = samples.mapNotNull { it.hr }
    val powers = if (file.sport == "cycling") perSecond(samples) { it.power } else null
    val speeds = if (file.sport == "running") perSecond(samples) { it.speed } else null
    val laps = file.laps.map { Lap(round(it.seconds, 1), it.meters?.let { m -> round(m, 1) }, it.avgHr, it.avgPower) }
        .ifEmpty { autoLaps(samples, if (file.sport == "cycling") 5000.0 else 1000.0) }
    val activity = OwnActivity(
        id = OWN_ID + startLocal, sport = file.sport, start = startLocal, seconds = round(seconds, 1),
        meters = (file.meters ?: samples.lastOrNull { it.distance != null }?.distance)?.takeIf { it > 0 }?.let { round(it, 1) },
        avgHr = file.avgHr ?: hrs.takeIf { it.isNotEmpty() }?.average()?.let { round(it, 0) },
        maxHr = file.maxHr ?: hrs.maxOrNull(),
        ascent = (file.ascent ?: ascent(samples))?.let { round(it, 0) },
        avgPower = file.avgPower ?: powers?.average()?.let { round(it, 0) },
        zoneSeconds = zoneSeconds(samples, bounds),
        power = powers?.let { meanMax(it, BEST_SECONDS) } ?: emptyMap(),
        speed = speeds?.let { meanMax(it, BEST_SECONDS.filter { d -> d >= 60 }) } ?: emptyMap(),  // en menos de 1 min manda el ruido del GPS
        laps = laps.take(MAX_LAPS), source = source,
    )
    return activity to detail(samples)
}

// ---------------------------------------------------------------- pantallas

@Serializable
data class Stat(val label: String, val value: String)

/** `label`: la fila entera con su cabecera, para el lector de pantalla («Vuelta 2: 5:12, 1,00 km, 5:12 /km, 148 ppm»). */
@Serializable
data class LapRow(val n: Int, val time: String, val distance: String, val pace: String, val hr: String, val label: String = "")

/** Un punto de una línea dentro de un cuadrado de lado 1 (x a la derecha, y hacia abajo): las apps solo la pintan. */
@Serializable
data class XY(val x: Double, val y: Double)

/**
 * Una gráfica de una actividad. `lines`: un tramo por trozo en marcha, porque una pausa corta la línea en vez de
 * arrastrar el último valor (R7 P10). `constant`: una serie que no cambia se escribe y no se dibuja. `summary`: el
 * nombre que lee el lector de pantalla.
 */
@Serializable
data class Chart(val label: String, val low: String, val high: String, val lines: List<List<XY>>,
                 val summary: String, val constant: String? = null, val from: String = "", val to: String = "")

@Serializable
data class ActivityRow(val id: String, val date: String, val title: String, val sport: String, val detail: String?)

@Serializable
data class ActivityScreen(
    val id: String,
    val title: String,
    val dateLabel: String,
    val sport: String,
    val stats: List<Stat>,
    val zoneMinutes: List<Int>,
    val laps: List<LapRow>,
    val bests: List<Stat>,
    val charts: List<Chart>,  // vacío en un dispositivo que no tiene las series
    val track: List<XY>,  // el recorrido, sin mapa de fondo; vacío sin GPS
    val source: String,
    val gear: String? = null,  // el material con el que se hizo (Gear.kt)
    val zones: List<ZoneRow> = emptyList(),  // los minutos por zona como filas con su nombre llano (R7 P7)
    val deletable: Boolean = true,  // una del reloj no se borra aquí
    val note: String? = null,  // en lugar del aviso de siempre cuando no hay gráficas ni recorrido
    val bestsTitle: String = BESTS_TITLE_DEVICE,  // de qué son las mejores medias: de esta actividad, no de siempre (AC-701)
    val zonesTitle: String = ZONES_TITLE,  // las zonas son de pulso (AC-010)
    val trackSummary: String = "",  // el recorrido dicho con palabras para el lector de pantalla (AC-004, AC-710)
    val route: TrackView? = null,  // el recorrido legible y con color (Track.kt); `track` es solo su línea, para quien aún no lo pinte
    val readings: List<Reading> = emptyList(),  // lo que dice cada punto: el cursor del recorrido y de las gráficas
)

const val ZONES_TITLE = "Tiempo en cada zona de pulso"
private const val BESTS_TITLE_DEVICE = "Tu mejor media en cada duración"

/** «La potencia media más alta de esta actividad, por duración»: no es un récord de siempre (el de Progreso, sí). */
internal fun bestsTitle(sport: String, power: Boolean): String =
    "${if (power) "La potencia media más alta" else if (sport == "cycling") "La velocidad media más alta" else "El ritmo medio más rápido"} de esta actividad, por duración"

/** «Recorrido de 6,00 km, dibujado sin mapa. Sale y vuelve al mismo punto.»: lo que el dibujo cuenta a quien no lo ve. */
internal fun trackSummary(track: List<XY>, meters: Double?, ascent: Double? = null, markEvery: Int = 0): String {
    if (track.size < 2) return ""
    val (first, last) = track.first() to track.last()
    val loop = hypot(first.x - last.x, first.y - last.y) < 0.05  // el dibujo mide 1 de lado
    return "Recorrido" + (meters?.let { " de ${km(it)}" } ?: "") + (ascent?.takeIf { it > 0 }?.let { ", con ${unitText("${pyRound(it)}", "m")} de desnivel" } ?: "") +
        ", dibujado sin mapa." + (if (loop) " Sale y vuelve al mismo punto." else "") +
        (if (markEvery > 0) " Lleva el inicio, el fin y una marca cada $markEvery ${if (markEvery == 1) "kilómetro" else "kilómetros"}." else "")
}

internal fun km(meters: Double) = unitText(fmt(meters / 1000, if (meters < 100000) 2 else 1).replace('.', ','), "km")

/** Ritmo a pie (/km), en el agua (/100 m) o velocidad en bici (km/h). */
internal fun speedText(sport: String, mps: Double): String = when {
    mps <= 0 -> "–"
    sport == "cycling" -> unitText(fmt(mps * 3.6, 1).replace('.', ','), "km/h")
    sport == "swimming_pool" -> unitText(raceTime(100 / mps / 60), "/100${NBSP}m")
    else -> unitText(raceTime(1000 / mps / 60), "/km")
}

internal fun durationLabel(seconds: Int): String = when {
    seconds < 60 -> unitText("$seconds", "s")
    seconds < 3600 -> unitText("${seconds / 60}", "min")
    else -> unitText("${seconds / 3600}", "h")
}

fun OwnActivity.title(): String = SPORT_LABEL[sport] ?: "Actividad"

internal fun activityRows(activities: List<OwnActivity>): List<ActivityRow> = activities.sortedByDescending { it.start }.map {
    ActivityRow(it.id, it.start.take(10), it.title(), it.sport, activityDetail(it.sport, it.meters, it.seconds, it.avgHr, null))
}

/**
 * Una serie como tramos de línea dentro del cuadrado, con el eje X en tiempo. Un tramo sin dato (la pausa, que deja su
 * grupo vacío) corta la línea en vez de arrastrar el valor anterior: antes la gráfica inventaba lo que no se midió y
 * comprimía las pausas (UX-R07-016).
 */
private fun line(values: List<Double?>, seconds: List<Double>): List<List<XY>> {
    val known = values.filterNotNull()
    if (known.size < 2) return emptyList()
    val (low, high) = known.min() to known.max()
    val total = (seconds.lastOrNull() ?: 0.0).takeIf { it > 0 } ?: return emptyList()
    val out = mutableListOf<List<XY>>()
    var run = mutableListOf<XY>()
    values.forEachIndexed { i, v ->
        if (v == null) {
            if (run.size > 1) out += run.toList()
            run = mutableListOf()
        } else {
            run += XY(round(seconds[i] / total, 4), round(if (high > low) 1 - (v - low) / (high - low) else 0.5, 4))
        }
    }
    if (run.size > 1) out += run.toList()
    return out
}

/** Debajo del título: «Fuera del plan · a las 08:30 · Garmin Forerunner». Igual en la tarjeta de lo planificado y de lo que no lo era. */
fun doneSubtitle(outside: Boolean, start: String?, origin: String?): String? =
    listOfNotNull("Fuera del plan".takeIf { outside }, start?.let { "a las $it" }, origin).joinToString(" · ").ifEmpty { null }

internal fun activityScreen(a: OwnActivity, detail: ActivityDetail?, gear: String?, zoneBounds: List<Double> = emptyList()): ActivityScreen {
    val stats = listOfNotNull(
        Stat("Tiempo", raceTime(a.seconds / 60)),
        a.meters?.let { Stat("Distancia", km(it)) },
        a.meters?.let { Stat(if (a.sport == "cycling") "Velocidad media" else "Ritmo medio", speedText(a.sport, it / a.seconds)) },
        a.avgHr?.let { Stat("Pulso medio", unitText("${pyRound(it)}", "ppm")) },
        a.maxHr?.let { Stat("Pulso máximo", unitText("${pyRound(it)}", "ppm")) },
        a.ascent?.takeIf { it > 0 }?.let { Stat("Desnivel", unitText("${pyRound(it)}", "m")) },
        a.avgPower?.let { Stat("Potencia media", unitText("${pyRound(it)}", "W")) },
    )
    val laps = if (a.laps.size < 2) emptyList() else a.laps.mapIndexed { i, l ->
        val row = LapRow(i + 1, raceTime(l.seconds / 60), l.meters?.let { km(it) } ?: "–",
            l.meters?.takeIf { it > 0 && l.seconds > 0 }?.let { speedText(a.sport, it / l.seconds) } ?: "–", l.avgHr?.let { "${pyRound(it)}" } ?: "–")
        // Una fila de Text suelta sonaba «5:12, 1,00 km, 148» sin decir de qué (UX-R07-017)
        row.copy(label = "Vuelta ${row.n}: ${row.time}, ${row.distance}, ${row.pace}, ${if (row.hr == "–") "sin pulso" else unitText(row.hr, "ppm")}")
    }
    val bests = a.power.map { (d, w) -> Stat(durationLabel(d), unitText("${pyRound(w)}", "W")) } +
        a.speed.map { (d, v) -> Stat(durationLabel(d), speedText(a.sport, v)) }
    val duration = raceTime(a.seconds / 60)
    fun chart(label: String, values: List<Double?>, text: (Double) -> String): Chart? {
        val known = values.filterNotNull()
        if (known.size < 2) return null
        val (low, high) = known.min() to known.max()
        // Una serie que no cambia se dice una sola vez («140 ppm todo el rato») y sin rango; dibujarla daba cuatro líneas planas
        // (UX-R07-016). También si el redondeo las deja iguales: «139,6 – 140,4» se lee «140 – 140» (AC-715)
        if (text(low) == text(high)) return Chart(label, "", "", emptyList(), "$label: ${text(low)} todo el rato",
            "${text(low)} todo el rato", "", "")
        val lines = line(values, detail!!.seconds).takeIf { it.isNotEmpty() } ?: return null
        // Antes el nombre era «Pulso: de 140 ppm a 140 ppm», que suena a evolución y no a mínimo y máximo
        val summary = "$label: entre ${text(low)} y ${text(high)}, media ${text(known.average())}"
        return Chart(label, text(low), text(high), lines, summary, null, "0:00", duration)
    }
    val charts = if (detail == null) emptyList() else listOfNotNull(
        chart("Pulso", detail.hr) { unitText("${pyRound(it)}", "ppm") },
        chart(if (a.sport == "cycling") "Velocidad" else "Ritmo", detail.speed) { speedText(a.sport, it) },
        chart("Altitud", detail.altitude) { unitText("${pyRound(it)}", "m") },
        chart("Potencia", detail.power) { unitText("${pyRound(it)}", "W") },
    )
    val zoneMinutes = a.zoneSeconds?.map { pyRound(it / 60) } ?: emptyList()
    val projected = detail?.let { project(it) }
    val route = projected?.points ?: emptyList()
    val view = detail?.let { trackView(a.sport, it, a.meters, zoneBounds) }
    return ActivityScreen(a.id, a.title(), dateLabel(a.start.take(10)) + ", " + a.start.substring(11, 16), a.sport, stats,
        zoneMinutes, laps, bests, charts, route,
        // «este móvil» era falso al verla en la web o en otro móvil (AC-008). Lo que llega del reloj lleva «Garmin
        // [modelo]», que es la atribución que exigen sus normas de marca y el aviso del 2026-12-23
        activitySource(a.source), gear,
        zones = zoneRows(zoneMinutes), bestsTitle = bestsTitle(a.sport, a.power.isNotEmpty()), trackSummary = trackSummary(route, a.meters, a.ascent, view?.markEvery ?: 0),
        route = view, readings = detail?.let { readings(a.sport, it, a.meters, projected) } ?: emptyList())
}

/**
 * De dónde salió la actividad, bajo su título. Lo que llegó del reloj dice «Garmin [modelo]»: es la atribución que
 * piden las normas de marca de Garmin, en texto plano y siempre a la vista.
 */
fun activitySource(source: String): String = when {
    source == "gps" -> "Grabada con Brivel"
    source.startsWith(GARMIN_SOURCE) -> garminSource(source.removePrefix(GARMIN_SOURCE).ifBlank { null })
    else -> "Importada de un archivo ${source.uppercase()}"
}

/** Qué hay y qué no de una actividad que no se importó: Brivel solo recibe su resumen, nunca el recorrido ni las series. */
const val DEVICE_ACTIVITY_NOTE = "De esta actividad Brivel solo recibe el resumen, no el recorrido ni las gráficas. " +
    "Si quieres verlos aquí, expórtala en FIT, GPX o TCX e impórtala en Entrenar › Actividades."

/**
 * El detalle de una actividad del reloj (Garmin, Salud, intervals.icu), que solo trae su resumen: sin vueltas, series ni
 * recorrido. Así se puede abrir desde donde se vea, con lo que se sabe de ella.
 */
internal fun deviceActivityScreen(a: JsonObject, title: String, athleteSource: String?): ActivityScreen? {
    val id = a["id"].str() ?: return null
    val sport = HEALTH_ACTIVITY_SPORTS[a["type"].str()] ?: return null
    val seconds = a["moving_time"].num()?.takeIf { it > 0 } ?: return null
    val meters = a["distance"].num()?.takeIf { it > 0 }
    val avgHr = a["average_heartrate"].num()
    val start = a["start_date_local"].str().orEmpty()
    val stats = listOfNotNull(
        Stat("Tiempo", raceTime(seconds / 60)),
        meters?.let { Stat("Distancia", km(it)) },
        meters?.let { Stat(if (sport == "cycling") "Velocidad media" else "Ritmo medio", speedText(sport, it / seconds)) },
        avgHr?.let { Stat("Pulso medio", unitText("${pyRound(it)}", "ppm")) },
        a["max_heartrate"].num()?.takeIf { it > 0 }?.let { Stat("Pulso máximo", unitText("${pyRound(it)}", "ppm")) },
        a["total_elevation_gain"].num()?.takeIf { it > 0 }?.let { Stat("Desnivel", unitText("${pyRound(it)}", "m")) },
        (a["icu_average_watts"].num() ?: a["average_watts"].num())?.takeIf { it > 0 }?.let { Stat("Potencia media", unitText("${pyRound(it)}", "W")) },
    )
    val zoneMinutes = a["icu_hr_zone_times"].nums().takeIf { it.sum() > 0 }?.map { pyRound(it / 60) } ?: emptyList()
    val day = if (start.length >= 10) dateLabel(start.take(10)) else ""  // sin fecha (el reloj puede no mandarla) no se inventa
    return ActivityScreen(id, title, day + if (start.length >= 16) ", " + start.substring(11, 16) else "", sport, stats,
        zoneMinutes, emptyList(), emptyList(), emptyList(), emptyList(), athleteSource ?: "De tu reloj, de Salud o de intervals.icu",
        zones = zoneRows(zoneMinutes), deletable = false,
        note = DEVICE_ACTIVITY_NOTE)
}

// ---------------------------------------------------------------- curvas (Progreso)

@Serializable
data class CurveRow(val duration: String, val recent: String, val best: String)

/** La mejor media en cada duración: en los últimos 90 días y en todo lo guardado. */
@Serializable
data class Curve(val title: String, val note: String?, val rows: List<CurveRow>)

/**
 * FTP estimado: el 95 % de la mejor potencia de 20 min de los últimos 90 días. [Práctica: es el test de 20 min de Allen y
 * Coggan, «Training and Racing with a Power Meter»; el libro no se ha podido leer aquí. Una sesión que no fue a tope lo
 * deja corto.] Solo se enseña: el plan no lo usa.
 */
internal fun estimatedFtp(activities: List<OwnActivity>, since: String): Double? =
    activities.filter { it.start >= since }.mapNotNull { it.power[1200] }.maxOrNull()?.let { 0.95 * it }

internal fun curves(activities: List<OwnActivity>, since: String): List<Curve> {
    fun curve(title: String, note: String?, values: (OwnActivity) -> Map<Int, Double>, text: (Double) -> String): Curve? {
        val rows = BEST_SECONDS.mapNotNull { d ->
            val best = activities.mapNotNull { values(it)[d] }.maxOrNull() ?: return@mapNotNull null
            val recent = activities.filter { it.start >= since }.mapNotNull { values(it)[d] }.maxOrNull()
            CurveRow(durationLabel(d), recent?.let(text) ?: "–", text(best))
        }
        return rows.takeIf { it.isNotEmpty() }?.let { Curve(title, note, it) }
    }
    val ftp = estimatedFtp(activities, since)?.let {
        "Potencia umbral estimada (FTP): ${unitText(pyRound(it).toString(), "W")}, el 95 % de tu mejor potencia de 20 minutos. Si esa sesión no fue a tope, el real es más alto."
    }
    return listOfNotNull(
        curve("Curva de potencia (bici)", ftp, { it.power }) { unitText("${pyRound(it)}", "W") },
        curve("Curva de ritmo (carrera)", null, { it.speed }) { speedText("running", it) },
    )
}
