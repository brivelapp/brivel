package app.brivel.app

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// Lectores de GPX y TCX, los dos formatos de texto (XML) en que Strava, Garmin Connect y casi todas las apps exportan una
// actividad. Los lee un recorrido propio (readTags) y no una librería de XML para no depender de nada: solo se toman las
// etiquetas que Brivel usa, con o sin prefijo de espacio de nombres (gpxtpx:hr, ns3:Watts).
// GPX 1.1: https://www.topografix.com/GPX/1/1/ y la extensión TrackPointExtension v1 de Garmin (hr).
// TCX: esquema TrainingCenterDatabase v2 de Garmin (Activity, Lap, Trackpoint) y ActivityExtension v2 (Speed, Watts).
// [Práctica: etiquetas comprobadas con exportaciones de Strava y Garmin Connect, 2026-11-15]

private val LAT = Regex("\\blat\\s*=\\s*[\"']([^\"']+)")
private val LON = Regex("\\blon\\s*=\\s*[\"']([^\"']+)")
private val SPORT = Regex("\\bSport\\s*=\\s*[\"']([^\"']*)")

/** Lo que va viendo `readTags`: una etiqueta que se abre, con sus atributos y el texto que la sigue, o que se cierra. */
private interface Tags {
    /** `false` para dejar de leer. */
    fun open(name: String, attributes: String, text: String): Boolean
    fun close(name: String): Boolean
}

/**
 * Recorre el XML una sola vez, de principio a fin. Con expresiones regulares, un archivo con miles de etiquetas sin cerrar se
 * releía entero por cada una y colgaba la app (ArchivosHostilesTest, 2026-12-30).
 */
private fun readTags(xml: String, tags: Tags) {
    var p = xml.indexOf('<')
    while (p >= 0) {
        val end = if (xml.startsWith("<!--", p)) xml.indexOf("-->", p).let { if (it < 0) it else it + 2 } else xml.indexOf('>', p)
        if (end < 0) return
        val next = xml.indexOf('<', end)
        val c = xml[p + 1]
        if (c != '!' && c != '?') {
            val closing = c == '/'
            val from = if (closing) p + 2 else p + 1
            var to = from
            while (to < end && !xml[to].isWhitespace() && xml[to] != '/') to++
            val name = xml.substring(from, to).substringAfterLast(':')
            val go = if (closing) tags.close(name) else {
                val alone = xml[end - 1] == '/'
                val text = if (alone || next < 0) "" else xml.substring(end + 1, next).trim()
                tags.open(name, xml.substring(to, end), text) && (!alone || tags.close(name))
            }
            if (!go) return
        }
        p = next
    }
}

private fun String?.number() = this?.toDoubleOrNull()?.takeIf { it.isFinite() }
private fun Regex.value(text: String) = find(text)?.groupValues?.get(1)

/** Un punto con lo que traía cada etiqueta (la primera de cada nombre). null si no tiene hora. */
private fun sample(time: String?, lat: Double?, lon: Double?, f: Map<String, String>, altitude: String, hr: String?, power: String?): FitSample? {
    val la = lat?.takeIf { it in -90.0..90.0 }
    val lo = lon?.takeIf { it in -180.0..180.0 }
    return FitSample(epoch(time) ?: return null, la?.takeIf { lo != null }, lo?.takeIf { la != null }, f[altitude].number(), hr.number(),
        f["DistanceMeters"].number(), f["Speed"].number(), power.number())
}

@OptIn(ExperimentalTime::class)
private fun epoch(text: String?): Long? = text?.let { t ->  // sin zona, se toma UTC, como hace Strava
    runCatching { Instant.parse(t).epochSeconds }.recoverCatching { Instant.parse(t + "Z").epochSeconds }.getOrNull()
}

/** El nombre del deporte de GPX o TCX → deporte de Brivel. Los tipos numéricos de algunas apps no se entienden. */
private fun textSport(name: String?): String {
    val s = name?.lowercase() ?: return "other"
    return when {
        "run" in s -> "running"
        "bik" in s || "cycl" in s || "ride" in s -> "cycling"
        "walk" in s || "hik" in s -> "walking"
        "swim" in s -> "swimming_pool"
        else -> "other"
    }
}

/** Lee un GPX: los puntos del recorrido de todos los tramos (trk/trkseg). Sin resumen: la app calcula los totales. */
fun parseGpx(text: String): FitFile {
    val samples = mutableListOf<FitSample>()
    var type: String? = null
    readTags(text, object : Tags {
        var inTrack = false
        var at: String? = null  // los atributos del punto que se está leyendo
        val f = HashMap<String, String>()

        override fun open(name: String, attributes: String, text: String): Boolean {
            when {
                name == "trk" -> inTrack = true
                name == "trkpt" -> { at = attributes; f.clear() }
                name == "type" && inTrack && type == null -> type = text
                at != null -> if (name !in f && text.isNotEmpty()) f[name] = text
            }
            return true
        }

        override fun close(name: String): Boolean {
            val a = at
            if (name == "trkpt" && a != null) {
                sample(f["time"], LAT.value(a).number(), LON.value(a).number(), f, "ele", f["hr"], f["power"] ?: f["PowerInWatts"])?.let { samples += it }
                at = null
            }
            return true
        }
    })
    samples.sortBy { it.time }
    require(samples.isNotEmpty()) { "Este GPX no tiene horas: parece una ruta, no una actividad hecha. Exporta la actividad desde tu reloj o app." }
    return FitFile(textSport(type), samples.first().time, null, null, null, null, null, null, samples, emptyList())
}

/** Lee un TCX: la primera actividad, con sus vueltas y sus puntos. Los totales son la suma de las vueltas. */
fun parseTcx(text: String): FitFile {
    val samples = mutableListOf<FitSample>()
    val laps = mutableListOf<FitLap>()
    var sport: String? = null
    var id: String? = null
    var finished = false
    readTags(text, object : Tags {
        var point: HashMap<String, String>? = null
        var lap: HashMap<String, String>? = null
        var inTrack = false
        var parent = ""  // <Value> no dice de qué es: del pulso, medio o del punto, lo dice la etiqueta de fuera

        override fun open(name: String, attributes: String, text: String): Boolean {
            if (sport == null) {
                if (name == "Activity") sport = SPORT.value(attributes)
                return true
            }
            when (name) {
                "Id" -> if (id == null) id = text
                "Lap" -> lap = HashMap()
                "Track" -> inTrack = true
                "Trackpoint" -> point = HashMap()
                "Value" -> (point ?: lap.takeUnless { inTrack })?.let { if (parent !in it && text.isNotEmpty()) it[parent] = text }
                else -> (point ?: lap.takeUnless { inTrack })?.let { if (name !in it && text.isNotEmpty()) it[name] = text }
            }
            parent = name
            return true
        }

        override fun close(name: String): Boolean {
            if (sport == null) return true
            when (name) {
                "Track" -> inTrack = false
                "Trackpoint" -> {
                    point?.let { f -> sample(f["Time"], f["LatitudeDegrees"].number(), f["LongitudeDegrees"].number(), f, "AltitudeMeters",
                        f["HeartRateBpm"], f["Watts"])?.let { samples += it } }
                    point = null
                }
                // Los totales de la vuelta, sin sus puntos (que también tienen DistanceMeters)
                "Lap" -> {
                    lap?.let { f -> f["TotalTimeSeconds"].number()?.takeIf { it > 0 }?.let { laps += FitLap(it, f["DistanceMeters"].number(), f["AverageHeartRateBpm"].number(), null) } }
                    lap = null
                }
                "Activity" -> { finished = true; return false }
            }
            return true
        }
    })
    require(finished) { "Este TCX no tiene ninguna actividad. Exporta la actividad desde tu reloj o app." }
    samples.sortBy { it.time }
    val start = epoch(id) ?: samples.firstOrNull()?.time
    require(start != null) { "Este TCX no tiene horas: parece una ruta, no una actividad hecha. Exporta la actividad desde tu reloj o app." }
    return FitFile(textSport(sport), start, laps.sumOf { it.seconds }.takeIf { it > 0 },
        laps.mapNotNull { it.meters }.takeIf { it.isNotEmpty() }?.sum(), null, null, null, null, samples, laps)
}

/** Lee un archivo de actividad FIT, GPX o TCX según lo que lleva dentro, no según su nombre. Devuelve el formato. */
fun parseActivityFile(bytes: ByteArray): Pair<List<FitFile>, String> {
    if (bytes.size >= 12 && bytes.decodeToString(8, 12) == ".FIT") return parseFit(bytes) to "fit"
    val text = bytes.decodeToString()
    return when {
        "<TrainingCenterDatabase" in text -> listOf(parseTcx(text)) to "tcx"
        "<gpx" in text -> listOf(parseGpx(text)) to "gpx"
        else -> throw IllegalArgumentException(IMPORT_FORMATS)
    }
}

/** Una actividad de un día entero, segundo a segundo, ocupa unos 20 MB en GPX. Las apps lo miran antes de abrir el archivo. */
const val MAX_IMPORT_BYTES = 60 * 1024 * 1024
const val IMPORT_TOO_BIG = "El archivo es demasiado grande para ser una actividad (más de 60 MB)."
private const val YEAR_1990 = 631152000L
private const val YEAR_2100 = 4102444800L

/** Un archivo de actividad ya leído y convertido (FIT, GPX o TCX), a falta de apuntarlo con `BrivelApp.addRead`. Un triatlón trae varias. */
class ReadActivity internal constructor(internal val files: List<FitFile>, internal val format: String)

/**
 * Primera fase de importar: lee y convierte el archivo sin tocar ningún estado, así que puede ir en un hilo de fondo.
 * Un archivo ilegible da el mismo error en llano que antes.
 */
@Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
fun readActivity(bytes: ByteArray): ReadActivity {
    require(bytes.size <= MAX_IMPORT_BYTES) { IMPORT_TOO_BIG }
    val (files, format) = runCatching { parseActivityFile(bytes) }.getOrElse {
        throw IllegalArgumentException(if (it is IllegalArgumentException) it.message else IMPORT_FORMATS)
    }
    require(files.all { it.start in YEAR_1990..YEAR_2100 }) { "La actividad no tiene una fecha válida: revisa la hora del dispositivo que la grabó" }
    return ReadActivity(files, format)
}
