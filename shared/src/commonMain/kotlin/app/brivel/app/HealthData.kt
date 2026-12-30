package app.brivel.app

// Datos de salud del propio móvil (Health Connect en Android, Apple Salud en iOS): la app funciona sin intervals.icu
// (docs/VISION.md §7, fase 3). Cada plataforma lee sus registros y los entrega con esta forma común; aquí se convierten
// al formato que ya usa el motor, así el plan, el calendario y Progreso no distinguen de dónde vienen.

import app.brivel.engine.K_ATL
import app.brivel.engine.K_CTL
import app.brivel.engine.hrTss
import app.brivel.engine.nextLoad
import app.brivel.engine.plusDays
import app.brivel.intervals.str
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.max
import kotlin.math.min

/** Un día de datos del reloj o la báscula, tal como los guarda el sistema. */
@Serializable
data class DailyHealth(
    val date: String,  // AAAA-MM-DD
    val sleepMinutes: Double? = null,
    val hrv: Double? = null,  // ms (RMSSD en Health Connect; SDNN en Apple Salud)
    val restingHr: Double? = null,
    val weightKg: Double? = null,
    val steps: Double? = null,
    val vo2max: Double? = null,
    // Más salud (VISION §9, bloque E): solo lo que miden el reloj y la báscula
    val deepSleepMinutes: Double? = null,
    val remSleepMinutes: Double? = null,
    val spo2: Double? = null,  // % de saturación de oxígeno
    val respiratoryRate: Double? = null,  // respiraciones por minuto
    val bodyFat: Double? = null,  // %
    val stress: Double? = null,  // 0–100, la media del día según el reloj (Garmin)
) {
    /** Este día con lo que le falte tomado de `other`. */
    fun or(other: DailyHealth?): DailyHealth = if (other == null) this else DailyHealth(date, sleepMinutes ?: other.sleepMinutes,
        hrv ?: other.hrv, restingHr ?: other.restingHr, weightKg ?: other.weightKg, steps ?: other.steps, vo2max ?: other.vo2max,
        deepSleepMinutes ?: other.deepSleepMinutes, remSleepMinutes ?: other.remSleepMinutes, spo2 ?: other.spo2,
        respiratoryRate ?: other.respiratoryRate, bodyFat ?: other.bodyFat, stress ?: other.stress)
}

/** Un tramo de sueño, en segundos desde 1970. */
data class SleepSpan(val start: Long, val end: Long)

/**
 * Minutos cubiertos por al menos un tramo. El móvil y el reloj (o dos apps) apuntan la misma noche cada uno por su
 * lado: sumar los tramos contaba la noche dos o tres veces (30 h de sueño en la primera lectura de Health Connect).
 */
fun coveredMinutes(spans: List<SleepSpan>): Double {
    var total = 0L
    var end = Long.MIN_VALUE
    for (s in spans.filter { it.end > it.start }.sortedBy { it.start }) {
        val from = max(s.start, end)
        if (s.end > from) total += s.end - from
        end = max(end, s.end)
    }
    return total / 60.0
}

/** Un entrenamiento registrado en el móvil. `zoneSeconds`: tiempo en las 7 zonas de FC, si se pudo calcular. */
@Serializable
data class Workout(
    val id: String,
    val sport: String,  // walking / running / cycling / swimming_pool / strength / other
    val start: String,  // AAAA-MM-DDTHH:MM:SS, hora local
    val minutes: Double,
    val avgHr: Double? = null,
    val maxHr: Double? = null,
    val zoneSeconds: List<Double>? = null,
    val distanceMeters: Double? = null,  // para los tiempos previstos de Progreso
    val device: String? = null,  // modelo del reloj (Garmin): su atribución lo pide
)

@Serializable
data class HealthSnapshot(
    val source: String,  // "Health Connect" o "Apple Salud"
    val days: List<DailyHealth>,
    val workouts: List<Workout>,
    val syncedAt: String,
)

private val ACTIVITY_TYPE = mapOf("running" to "Run", "cycling" to "Ride", "swimming_pool" to "Swim",
    "walking" to "Walk", "strength" to "WeightTraining")

/** FC máxima estimada por la edad (Tanaka 2001: 208 − 0,7 × edad) cuando no hay una medida. [Verificado: Tanaka 2001] */
fun estimatedMaxHr(age: Int): Double = 208 - 0.7 * age

/** FC máx.: la más alta medida en tus entrenamientos (sin picos imposibles, > 220) o la de tu edad si es mayor. */
private fun maxHrOf(workouts: List<Workout>, age: Int): Double =
    max(workouts.mapNotNull { it.maxHr }.filter { it <= 220 }.maxOrNull() ?: 0.0, estimatedMaxHr(age))

/**
 * Umbral (LTHR) de un deporte con tus entrenamientos: la FC media de tu sesión más dura de 20–70 min. En el test de Friel
 * la FC media de 20 min a tope ≈ LTHR [Práctica]; un entrenamiento normal queda por debajo, así que solo vale si fue duro
 * de verdad (≥ 85 % de tu FC máx.) y nunca pasa del 95 % [Inferencia en los dos límites]. null: sin una sesión así, el
 * plan usa el esfuerzo percibido y propone un test.
 */
fun estimatedLthr(workouts: List<Workout>, sport: String, maxHr: Double): Double? =
    workouts.filter { it.sport == sport && it.minutes in 20.0..70.0 }.mapNotNull { it.avgHr }.maxOrNull()
        ?.takeIf { it >= 0.85 * maxHr }?.let { min(it, 0.95 * maxHr) }

private val SETTING_TYPE = mapOf("running" to "Run", "cycling" to "Ride")

/** Carga por hora sin pulso, a esfuerzo moderado de cada deporte (un paseo no carga como un rodaje). [Inferencia] */
private val LOAD_PER_HOUR = mapOf("walking" to 25.0, "running" to 60.0, "cycling" to 45.0, "swimming_pool" to 50.0,
    "strength" to 35.0)

private const val HISTORY_DAYS = 3660  // diez años: una fecha vieja suelta no hace rellenar décadas de días vacíos

/**
 * Los datos del móvil en el formato de intervals.icu que usa el motor. La carga de cada entrenamiento se estima con la
 * FC media (hrTSS, con tu umbral estimado o el 90 % de la FC máx.) o, sin pulso, por hora según el deporte
 * (`LOAD_PER_HOUR`); con ella salen la forma física (CTL) y la fatiga (ATL) de cada día. [Inferencia: aproximaciones]
 */
fun healthCache(snapshot: HealthSnapshot, profile: UserProfile?, today: LocalDate): IntervalsCache {
    val age = profile?.birthYear?.let { today.year - it } ?: 40
    val maxHr = maxHrOf(snapshot.workouts, age)
    val lthrs = SETTING_TYPE.keys.associateWith { estimatedLthr(snapshot.workouts, it, maxHr) }
    val rest = snapshot.days.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average() ?: 60.0

    fun load(w: Workout): Double = w.avgHr?.takeIf { it > rest }
        ?.let { hrTss(w.minutes * 60, it, rest, lthrs[w.sport] ?: (0.9 * maxHr)) }
        ?: (w.minutes / 60 * (LOAD_PER_HOUR[w.sport] ?: 40.0))

    val loadByDay = snapshot.workouts.groupBy { it.start.take(10) }.mapValues { (_, ws) -> ws.sumOf { load(it) } }
    val byDay = snapshot.days.associateBy { it.date }
    val first = (snapshot.days.map { it.date } + loadByDay.keys).minOrNull()?.let { maxOf(LocalDate.parse(it), today.plusDays(-HISTORY_DAYS)) } ?: today
    var ctl = 0.0
    var atl = 0.0
    val wellness = mutableListOf<JsonObject>()
    var d = first
    while (d <= today) {
        val key = d.toString()
        val tss = loadByDay[key] ?: 0.0
        ctl = nextLoad(ctl, tss, K_CTL)
        atl = nextLoad(atl, tss, K_ATL)
        val h = byDay[key]
        wellness += buildJsonObject {
            put("id", key)
            put("ctl", ctl)
            put("atl", atl)
            h?.sleepMinutes?.let { put("sleepSecs", it * 60) }
            h?.hrv?.let { put("hrv", it) }
            h?.restingHr?.let { put("restingHR", it) }
            h?.weightKg?.let { put("weight", it) }
            h?.steps?.let { put("steps", it) }
            h?.vo2max?.let { put("vo2max", it) }
            h?.deepSleepMinutes?.let { put("brivel_deep", it) }
            h?.remSleepMinutes?.let { put("brivel_rem", it) }
            h?.spo2?.let { put("spO2", it) }
            h?.respiratoryRate?.let { put("respiration", it) }
            h?.bodyFat?.let { put("bodyFat", it) }
            h?.stress?.let { put("brivel_stress", it) }
        }
        d = d.plusDays(1)
    }
    val activities = snapshot.workouts.mapNotNull { w ->
        val type = ACTIVITY_TYPE[w.sport] ?: return@mapNotNull null
        buildJsonObject {
            put("id", w.id)
            put("type", type)
            put("start_date_local", w.start)
            put("moving_time", w.minutes * 60)
            put("icu_training_load", load(w))
            w.avgHr?.let { put("average_heartrate", it) }
            w.maxHr?.let { put("max_heartrate", it) }
            w.distanceMeters?.takeIf { it > 0 }?.let { put("distance", it) }
            if (w.id.startsWith(GARMIN_ID)) put("brivel_source", garminSource(w.device))
            w.zoneSeconds?.let { z -> put("icu_hr_zone_times", JsonArray(z.map { JsonPrimitive(it) })) }
        }
    }
    // Como los ajustes de deporte de intervals.icu: así fillPhysiology da zonas y objetivos de FC con tus datos
    val athlete = buildJsonObject {
        put("icu_resting_hr", rest)
        put("sportSettings", JsonArray(lthrs.mapNotNull { (sport, lthr) ->
            lthr?.let { buildJsonObject { put("types", JsonArray(listOf(JsonPrimitive(SETTING_TYPE[sport]!!)))); put("lthr", it); put("max_hr", maxHr) } }
        }))
    }
    return IntervalsCache(athlete, wellness, activities, snapshot.syncedAt)
}

/** Los límites de las 7 zonas de FC (ppm) con los que cada plataforma reparte los pulsos de un entrenamiento. */
fun heartRateZoneBounds(profile: UserProfile?, today: LocalDate, measuredMaxHr: Double?, workouts: List<Workout> = emptyList()): List<Double> {
    val age = profile?.birthYear?.let { today.year - it } ?: 40
    val maxHr = max(measuredMaxHr ?: 0.0, maxHrOf(workouts, age))
    // Tu umbral estimado si hay una sesión dura de carrera (o de bici); si no, el 90 % de la FC máx. [Inferencia]
    val lthr = estimatedLthr(workouts, "running", maxHr) ?: estimatedLthr(workouts, "cycling", maxHr) ?: (0.9 * maxHr)
    // Límites superiores de Z1, Z2, Z3, Z4, Z5a y Z5b en % de la LTHR (como intervals.icu con zonas de Friel)
    return listOf(0.81, 0.89, 0.93, 0.99, 1.02, 1.06).map { it * lthr }
}

/** Lo último que dio deviceData y de qué objetos salió. Inmutable: se cambia entero, así otro hilo nunca lo ve a medias. */
private class DeviceDataMemo(d: AppData, val today: LocalDate, val result: IntervalsCache?) {
    private val inputs = d.deviceInputs()
    private val birthYear = d.profile?.birthYear
    fun matches(d: AppData, day: LocalDate) = day == today && d.profile?.birthYear == birthYear &&
        d.deviceInputs().zip(inputs).all { (a, b) -> a === b }
}

// Lo único que lee deviceData, además del año de nacimiento (healthCache: la FC máxima)
private fun AppData.deviceInputs() = listOf(activities, cache, health, garmin)

// Con un año de reloj, convertirlo cuesta cientos de ms, y lo piden el plan, Progreso, las medallas y el material (este
// en cada cambio, aunque solo sea una serie: data.copy conserva los demás objetos). Mismos objetos y mismo día: lo mismo.
private var lastDeviceData: DeviceDataMemo? = null

/** Los datos del reloj o del móvil, sea cual sea la fuente: intervals.icu primero (es más completo), si no el móvil y Garmin. */
fun AppData.deviceData(today: LocalDate): IntervalsCache? {
    lastDeviceData?.takeIf { it.matches(this, today) }?.let { return it.result }
    return buildDeviceData(today).also { lastDeviceData = DeviceDataMemo(this, today, it) }
}

private fun AppData.buildDeviceData(today: LocalDate): IntervalsCache? {
    val own = activities.map { it.workout() }
    if (cache == null) return withOwn(own, combinedHealth(health, garmin))?.let { healthCache(it, profile, today) }
    if (own.isEmpty()) return cache
    // Con intervals.icu mandan sus actividades y su forma; las propias que no estén allí se añaden a la lista, pero su
    // carga no entra en la forma, que calcula intervals.icu
    val starts = cache.activities.mapNotNull { a -> a["start_date_local"].str()?.takeIf { it.length >= 16 } }.map { minuteOf(it) }
    val extra = own.filter { w -> startsApart(w.start, starts) }
    if (extra.isEmpty()) return cache
    return cache.copy(activities = cache.activities + healthCache(HealthSnapshot("Brivel", emptyList(), extra, ""), profile, today).activities)
}

/**
 * Las actividades propias con las del reloj: una del reloj que empieza a menos de 5 minutos de una propia es la misma.
 * También es la misma si comparte id, que es lo que pasa con el fichero que manda Garmin: lleva el id de su resumen, y
 * la hora puede no cuadrar al minuto porque el resumen la da con el desfase del reloj y el fichero con el suyo.
 */
private fun withOwn(own: List<Workout>, others: HealthSnapshot?): HealthSnapshot? {
    if (own.isEmpty()) return others
    val starts = own.map { minuteOf(it.start) }
    val ids = own.map { it.id }.toSet()
    val rest = others?.workouts?.filter { w -> w.id !in ids && startsApart(w.start, starts) } ?: emptyList()
    return HealthSnapshot(others?.source ?: "Brivel", others?.days ?: emptyList(), (own + rest).sortedBy { it.start },
        others?.syncedAt ?: own.maxOf { it.start }.take(10))
}

// ---------------------------------------------------------------- atribución de Garmin (Garmin API Brand Guidelines)

internal const val GARMIN_ID = "garmin-"  // id de las actividades que llegan por el relevo (brivel-garmin/src/convert.ts)

/** «Garmin [modelo]» bajo cada dato de Garmin; sin modelo, «Garmin». El modelo a veces ya empieza por «Garmin». */
fun garminSource(device: String?): String = when {
    device.isNullOrBlank() -> "Garmin"
    device.startsWith("Garmin", ignoreCase = true) -> device
    else -> "Garmin $device"
}

/** Para lo calculado con sus datos (el plan, la forma, los tiempos previstos): las normas piden decir que contribuyen. */
const val GARMIN_DERIVED = "Calculado en parte con datos de dispositivos Garmin."

/** Si lo que usa el motor viene en parte de Garmin (sin intervals.icu, que manda si está vinculado). */
internal fun AppData.usesGarmin(): Boolean = cache == null && garmin != null && (garmin.days.isNotEmpty() || garmin.workouts.isNotEmpty())

/**
 * El fichero que grabó el reloj, tal cual (Activity API 2.1, §6.4), para verlo como uno importado a mano: con su
 * recorrido y sus gráficas. El `id` es el mismo que el del resumen, así que la actividad sustituye al resumen en vez
 * de salir dos veces.
 */
@Serializable
data class GarminFile(val id: String, val kind: String, val bytes: String, val device: String? = null, val start: String? = null)

/** Un envío de Garmin ya descifrado en el dispositivo: el relevo lo prepara con el formato de Brivel. */
@Serializable
data class GarminDelivery(val v: Int, val days: List<DailyHealth> = emptyList(), val workouts: List<Workout> = emptyList(),
    val files: List<GarminFile> = emptyList())

/** De dónde viene una actividad guardada con el fichero del reloj: `garmin:[modelo]`, para la atribución obligatoria. */
const val GARMIN_SOURCE = "garmin:"

private const val GARMIN_DAYS = 730  // lo que se guarda de Garmin: dos años

/**
 * Un envío con lo que ya había: Garmin manda cada dato por separado y lo corrige al volver a sincronizar el reloj, así
 * que en cada día el dato nuevo sustituye al anterior sin borrar los demás; las actividades, por id.
 */
fun mergeGarmin(old: HealthSnapshot?, delivery: GarminDelivery, today: LocalDate): HealthSnapshot {
    val since = today.plusDays(-GARMIN_DAYS).toString()
    val days = (old?.days ?: emptyList()).associateBy { it.date }.toMutableMap()
    for (n in delivery.days) {
        days[n.date] = n.or(days[n.date])
    }
    val workouts = ((old?.workouts ?: emptyList()) + delivery.workouts).associateBy { it.id }.values
    return HealthSnapshot("Garmin", days.values.filter { it.date >= since }.sortedBy { it.date },
        workouts.filter { it.start >= since }.sortedBy { it.start }, today.toString())
}

/**
 * Móvil y Garmin juntos. Cada día manda lo de Garmin (lo midió el reloj) y el móvil rellena lo que falte. Una actividad
 * del móvil que empieza a menos de 5 minutos de una de Garmin es la misma, que Garmin Connect copia en Salud.
 * [Inferencia: los 5 minutos]
 */
fun combinedHealth(phone: HealthSnapshot?, garmin: HealthSnapshot?): HealthSnapshot? {
    if (phone == null || garmin == null) return phone ?: garmin
    val fromGarmin = garmin.days.associateBy { it.date }
    val fromPhone = phone.days.associateBy { it.date }
    val days = (phone.days.map { it.date } + garmin.days.map { it.date }).distinct().sorted().map { date ->
        val p = fromPhone[date]
        fromGarmin[date]?.or(p) ?: p!!
    }
    val starts = garmin.workouts.map { minuteOf(it.start) }
    val phoneOnly = phone.workouts.filter { w -> startsApart(w.start, starts) }
    return HealthSnapshot("${phone.source} y Garmin", days, (garmin.workouts + phoneOnly).sortedBy { it.start },
        maxOf(phone.syncedAt, garmin.syncedAt))
}

/** Ninguna de `starts` (minutos) empieza a menos de 5 minutos de `start`. Lee `start` una vez: leer la hora es caro en la web. */
private fun startsApart(start: String, starts: List<Long>): Boolean =
    starts.isEmpty() || minuteOf(start).let { m -> starts.none { kotlin.math.abs(it - m) < 5 } }

internal fun minuteOf(start: String): Long =
    kotlinx.datetime.LocalDateTime.parse(start.take(19)).let { it.date.toEpochDays() * 1440L + it.hour * 60 + it.minute }
