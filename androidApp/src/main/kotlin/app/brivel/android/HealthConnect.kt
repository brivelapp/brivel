package app.brivel.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.brivel.app.SleepSpan
import app.brivel.app.coveredMinutes
import app.brivel.app.DailyHealth
import app.brivel.app.HealthSnapshot
import app.brivel.app.BrivelApp
import app.brivel.app.Workout
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.reflect.KClass

/** Lee de Health Connect lo que usan el plan y Progreso (solo lectura) y lo entrega al núcleo. */
class HealthConnectReader(private val context: Context) {
    private val types: List<KClass<out Record>> = listOf(SleepSessionRecord::class, HeartRateVariabilityRmssdRecord::class,
        RestingHeartRateRecord::class, WeightRecord::class, StepsRecord::class, Vo2MaxRecord::class,
        ExerciseSessionRecord::class, HeartRateRecord::class, DistanceRecord::class,
        OxygenSaturationRecord::class, RespiratoryRateRecord::class, BodyFatRecord::class)

    val permissions: Set<String> = types.map { HealthPermission.getReadPermission(it) }.toSet() +
        HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

    /** Health Connect viene con Android 14 o posterior; en versiones anteriores hay que instalarlo. */
    val available: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun granted(): Set<String> = if (available) client.permissionController.getGrantedPermissions() else emptySet()

    private suspend fun <T : Record> read(type: KClass<T>, from: Instant, to: Instant): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(from, to), pageToken = token))
            out += response.records
            token = response.pageToken
        } while (token != null)
        return out
    }

    /** Lee los últimos `days` días y los guarda en la app. Lo que no tenga permiso se omite. */
    suspend fun sync(app: BrivelApp, days: Long = 365) {
        val granted = granted()
        val zone = ZoneId.systemDefault()
        val to = Instant.now()
        val from = to.minus(Duration.ofDays(days))
        fun date(i: Instant): String = i.atZone(zone).toLocalDate().toString()
        suspend fun <T : Record> maybe(type: KClass<T>): List<T> =
            if (HealthPermission.getReadPermission(type) in granted) read(type, from, to) else emptyList()

        val nights = maybe(SleepSessionRecord::class).groupBy { date(it.endTime) }
        fun span(from: Instant, to: Instant) = SleepSpan(from.epochSecond, to.epochSecond)
        // Dormido: las fases de sueño si las hay (sin despierto ni fuera de la cama); si no, la sesión entera
        val sleep = nights.mapValues { (_, s) ->
            coveredMinutes(s.flatMap { n ->
                n.stages.filter { it.stage in ASLEEP }.map { span(it.startTime, it.endTime) }
                    .ifEmpty { listOf(span(n.startTime, n.endTime)) }
            })
        }.filterValues { it > 0 }
        // Minutos de una fase del sueño cada noche, si el reloj las apunta
        fun stage(type: Int) = nights.mapValues { (_, s) ->
            coveredMinutes(s.flatMap { n -> n.stages.filter { it.stage == type }.map { span(it.startTime, it.endTime) } })
        }.filterValues { it > 0 }
        val deep = stage(SleepSessionRecord.STAGE_TYPE_DEEP)
        val rem = stage(SleepSessionRecord.STAGE_TYPE_REM)
        val spo2 = maybe(OxygenSaturationRecord::class).groupBy { date(it.time) }.mapValues { (_, r) -> r.map { it.percentage.value }.average() }
        val breathing = maybe(RespiratoryRateRecord::class).groupBy { date(it.time) }.mapValues { (_, r) -> r.map { it.rate }.average() }
        val fat = maybe(BodyFatRecord::class).groupBy { date(it.time) }.mapValues { (_, r) -> r.maxBy { it.time }.percentage.value }
        val hrv = maybe(HeartRateVariabilityRmssdRecord::class).groupBy { date(it.time) }
            .mapValues { (_, r) -> r.map { it.heartRateVariabilityMillis }.average() }
        val resting = maybe(RestingHeartRateRecord::class).groupBy { date(it.time) }
            .mapValues { (_, r) -> r.minOf { it.beatsPerMinute }.toDouble() }
        val weight = maybe(WeightRecord::class).groupBy { date(it.time) }
            .mapValues { (_, r) -> r.maxBy { it.time }.weight.inKilograms }
        // El total del día que calcula Health Connect: sumar registros contaría dos veces lo del móvil y el reloj.
        // Desde medianoche: empezar a la hora actual cortaba cada «día» de esa hora a la misma del día siguiente
        val steps = if (HealthPermission.getReadPermission(StepsRecord::class) !in granted) emptyMap() else client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL),
                stepsWindow(LocalDate.now(zone), days, LocalDateTime.ofInstant(to, zone)).let { (from, until) -> TimeRangeFilter.between(from, until) }, Period.ofDays(1)),
        ).mapNotNull { r -> r.result[StepsRecord.COUNT_TOTAL]?.let { r.startTime.toLocalDate().toString() to it.toDouble() } }.toMap()
        val vo2 = maybe(Vo2MaxRecord::class).groupBy { date(it.time) }
            .mapValues { (_, r) -> r.maxBy { it.time }.vo2MillilitersPerMinuteKilogram }
        val dates = (sleep.keys + hrv.keys + resting.keys + weight.keys + steps.keys + vo2.keys + spo2.keys + breathing.keys + fat.keys).sorted()
        val dailies = dates.map { d ->
            DailyHealth(d, sleep[d], hrv[d], resting[d], weight[d], steps[d], vo2[d], deep[d], rem[d], spo2[d], breathing[d], fat[d])
        }

        // Pulso solo durante cada entrenamiento nuevo: leer el de todo el año (cientos de miles de muestras de un reloj)
        // tardaba minutos y dejaba la pantalla cargando. Los ya leídos se quedan como estaban
        val heartAllowed = HealthPermission.getReadPermission(HeartRateRecord::class) in granted
        // Sin pulso guardado y con permiso ahora (se dio después): se vuelve a leer
        val known = app.data.health?.workouts.orEmpty().filter { it.avgHr != null || !heartAllowed }.associateBy { it.id }
        val sessions = maybe(ExerciseSessionRecord::class).filter { it.exerciseType in SPORTS }
        val heart = sessions.filter { it.metadata.id !in known }.associate { s ->
            s.metadata.id to (if (!heartAllowed) emptyList() else read(HeartRateRecord::class, s.startTime, s.endTime)
                .flatMap { r -> r.samples.map { it.time to it.beatsPerMinute.toDouble() } }
                .filter { it.first >= s.startTime && it.first <= s.endTime }.sortedBy { it.first })
        }
        val measuredMax = heart.values.flatten().maxOfOrNull { it.second }
        val bounds = app.zoneBounds(measuredMax)
        val local = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
        val distances = maybe(DistanceRecord::class)
        val workouts = sessions.map { s ->
            known[s.metadata.id]?.let { return@map it }
            val samples = heart[s.metadata.id].orEmpty()
            // Tiempo en cada zona: cada pulso cuenta hasta el siguiente (como mucho 10 s, para no inventar huecos)
            val zones = DoubleArray(7)
            samples.zipWithNext { a, b ->
                val secs = minOf(Duration.between(a.first, b.first).seconds.toDouble(), 10.0)
                zones[bounds.indexOfFirst { a.second < it }.let { if (it == -1) 6 else it }] += secs
            }
            Workout(id = s.metadata.id, sport = SPORTS.getValue(s.exerciseType), start = s.startTime.atZone(zone).format(local),
                minutes = Duration.between(s.startTime, s.endTime).seconds / 60.0,
                avgHr = samples.map { it.second }.takeIf { it.isNotEmpty() }?.average(),
                maxHr = samples.maxOfOrNull { it.second },
                zoneSeconds = if (zones.sum() > 0) zones.toList() else null,
                distanceMeters = sessionMeters(s.startTime, s.endTime, s.metadata.dataOrigin.packageName,
                    distances.map { Distance(it.startTime, it.endTime, it.metadata.dataOrigin.packageName, it.distance.inMeters) }))
        }
        app.importHealth(HealthSnapshot("Health Connect", dailies, workouts, LocalDate.now().toString()))
    }

    companion object {
        private val ASLEEP = setOf(SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_LIGHT,
            SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM)
        private val SPORTS = mapOf(
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING to "running",
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to "running",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING to "cycling",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to "cycling",
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to "swimming_pool",
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER to "swimming_pool",
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING to "walking",
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING to "walking",
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING to "strength",
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING to "strength",
        )
    }
}

/** Un tramo de distancia de Health Connect y la app que lo escribió. */
internal data class Distance(val start: Instant, val end: Instant, val origin: String, val meters: Double)

/**
 * Los metros de una sesión: solo los que escribió la misma app que la sesión. Sumar los de cualquier app metía en la
 * bici estática los pasos que el móvil o el reloj contaban a la vez (la madre de Gabriel, a veces, 2026-12-01).
 * null: esa app no apunta distancia, y Brivel no se la inventa.
 */
internal fun sessionMeters(start: Instant, end: Instant, origin: String, distances: List<Distance>): Double? =
    distances.filter { it.origin == origin && it.start >= start && it.end <= end }.sumOf { it.meters }.takeIf { it > 0 }

/** Los días de pasos van de medianoche a medianoche (Health Connect los agrupa desde el inicio): empezar a la hora de
 *  sincronizar cortaba cada «día» a esa hora y Brivel marcaba 13 918 donde Health Connect decía 9 640 (2026-11-18). */
internal fun stepsWindow(today: LocalDate, days: Long, now: LocalDateTime): Pair<LocalDateTime, LocalDateTime> =
    today.minusDays(days).atStartOfDay() to now

/** Health Connect, para dar allí el permiso que se negó (UX T6, P12). */
fun openHealthConnect(context: Context) = context.startActivity(
    HealthConnectClient.getHealthConnectManageDataIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

/** La ficha de Health Connect en Google Play, para el móvil que no la tiene (UX T6, P12). */
fun installHealthConnect(context: Context) = context.startActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
