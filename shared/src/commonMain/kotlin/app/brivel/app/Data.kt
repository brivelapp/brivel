package app.brivel.app

// Lo que la app guarda en el propio móvil (docs/VISION.md §7): sin cuentas. Los datos de salud solo salen del dispositivo
// en la copia cifrada de «Otros dispositivos», si se activa; la clave de intervals.icu va aparte, en el almacén seguro
// del sistema (Keystore o Llavero).

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Almacén de texto clave → valor de cada plataforma (SharedPreferences en Android, UserDefaults en iOS). */
interface KeyValueStore {
    fun read(key: String): String?
    fun write(key: String, value: String?)
}

/** Qué quiere conseguir el usuario. El objetivo vive fuera del perfil y siempre se puede cambiar (VISION §5). */
// HEALTH ya no se ofrece (2026-11-17): se queda para leer datos antiguos y `migrate` lo pasa a FITNESS, que hacía el mismo plan
// OWN (formato 12): sin plan, «Ya tengo mi rutina»: Brivel no genera sesiones; Hoy y el calendario enseñan tus rutinas
enum class GoalKind { RACE, FITNESS, STRENGTH, HEALTH, OWN }

@Serializable
data class RaceInfo(
    val name: String,
    val sport: String,  // running / cycling / swimming_pool / swimming_open / triathlon / duathlon
    val date: String,  // AAAA-MM-DD
    val priority: String = "A",
    val distanceKm: Double? = null,
    val trail: Boolean = false,
)

@Serializable
data class UserGoal(
    val kind: GoalKind,
    val race: RaceInfo? = null,
    val since: String,
    val otherRaces: List<RaceInfo> = emptyList(),  // preparatorias (B o C) antes de la principal
)

@Serializable
data class UserProfile(
    val birthYear: Int? = null,
    val level: String = "beginner",  // beginner / intermediate / advanced
    val strength: String = "bodyweight",  // gym / bodyweight / none
    val cardio: List<String> = listOf("walking"),  // walking / running / cycling / swimming_pool
    val days: Map<String, Int> = mapOf("MON" to 45, "WED" to 45, "SAT" to 60),  // día → minutos disponibles
    val renameActivities: Boolean = true,  // poner a las actividades de intervals.icu un título que diga lo que fueron
    val screening: app.brivel.engine.Screening? = null,  // cuestionario de salud del ACSM
)

@Serializable
data class ManualDone(val date: String, val sport: String)

/** Lo levantado en un ejercicio un día: peso (null con tu peso corporal), repeticiones por serie y series. Formato v2. */
@Serializable
data class LiftLog(val date: String, val exercise: String, val weightKg: Double?, val reps: Int, val sets: Int,
    val rir: Int? = null)  // rir: solo en el resumen del día (daySummaries), la menor reserva apuntada

/**
 * Una serie de fuerza: peso (null con tu peso corporal) y repeticiones, o segundos en los ejercicios por tiempo; `rir`:
 * las repeticiones que te quedaban, si lo apuntaste.
 */
@Serializable
data class SetLog(val date: String, val exercise: String, val set: Int, val weightKg: Double?, val reps: Int, val rir: Int? = null,
    val kind: String? = null)  // tipo de serie (SET_KINDS); null: normal

/** Tipos de serie que se pueden marcar, además de la normal. Las de calentamiento y las descendentes no cuentan para la progresión. */
val SET_KINDS = mapOf("warmup" to "Calentamiento", "drop" to "Descendente", "failure" to "Al fallo")

/** Las claves de SET_KINDS en su orden (un diccionario de Swift no lo guarda). */
val SET_KIND_KEYS: List<String> = SET_KINDS.keys.toList()

/** Las series que cuentan como trabajo: ni calentamiento ni descendentes. */
fun SetLog.counts(): Boolean = kind != "warmup" && kind != "drop"

/**
 * Entreno libre: la fuerza de ese día la decide el usuario, sin plan ni rutina asignada. Uno por día; sustituye a la
 * fuerza del plan de ese día (o la añade). `rir`: la reserva que se pide en cada serie.
 */
@Serializable
data class FreeWorkout(val date: String, val name: String, val exercises: List<RoutineExercise> = emptyList(), val rir: Int = 2)

/** Una medida corporal apuntada a mano (MEASURES): una por día y tipo. No se llama Measurement: en Swift ya existe uno. */
@Serializable
data class BodyMeasure(val date: String, val kind: String, val value: Double)

/** Cambios de una semana (acumulados) desde `since`; `earlier`: los anteriores de esa semana, para que lo pasado no cambie. */
@Serializable
data class WeekChange(val changes: Map<String, Int>, val since: String, val earlier: List<WeekChange> = emptyList()) {
    fun steps(): List<Pair<Map<String, Int>, kotlinx.datetime.LocalDate>> =
        (earlier + copy(earlier = emptyList())).map { it.changes to kotlinx.datetime.LocalDate.parse(it.since) }
}

@Serializable
data class Readiness(val sleep: Int, val energy: Int, val soreness: Int)

/** Copia local de lo descargado de intervals.icu: Progreso y el plan funcionan sin conexión. */
@Serializable
data class IntervalsCache(
    val athlete: JsonObject,
    val wellness: List<JsonObject>,
    val activities: List<JsonObject>,
    val syncedAt: String,
)

/**
 * La conexión con Garmin (política de privacidad, apartado 5): la clave X25519 con la que el relevo cifra cada envío y
 * el token del buzón, en base64url. Va en los datos para que la sincronización la lleve, cifrada de extremo a extremo,
 * a los demás dispositivos de la misma sesión: cualquiera de ellos descarga y abre el buzón. No sale al exportar.
 */
@Serializable
data class GarminLink(val privateKey: String, val publicKey: String, val token: String, val since: String)

/** Versión del formato guardado: al cambiarlo, `migrate` adapta los datos antiguos (sin servidor no hay migraciones). */
const val SCHEMA = 12

/** Campo nuevo: añádelo también a `merge` (sync/Merge.kt), o un cambio de otro dispositivo pisará el de este. */
@Serializable
data class AppData(
    val schema: Int = SCHEMA,
    val profile: UserProfile? = null,
    val goal: UserGoal? = null,
    val blockStart: String? = null,  // lunes en que empezó el plan sin fecha: desde ahí se reconstruye cada semana (HealthPlan.stepHistory)
    val manualDone: List<ManualDone> = emptyList(),
    val weekChanges: Map<String, WeekChange> = emptyMap(),  // lunes → cambios de esa semana
    val readiness: Map<String, Readiness> = emptyMap(),  // fecha → respuestas del día
    val choices: Map<String, Map<String, String>> = emptyMap(),  // fecha → deporte planificado → deporte elegido
    val renamed: Set<String> = emptySet(),  // actividades ya renombradas en intervals.icu
    val cache: IntervalsCache? = null,
    val intervalsAthlete: String? = null,  // ID del atleta (no es secreto); la clave va en el almacén seguro
    val health: HealthSnapshot? = null,  // Health Connect o Apple Salud, leídos en el propio móvil
    val garmin: HealthSnapshot? = null,  // Garmin Connect, por el relevo cifrado (se acumula: cada envío trae una parte)
    val garminLink: GarminLink? = null,  // conexión con Garmin, compartida por la sincronización
    val lifts: List<LiftLog> = emptyList(),  // formato v2 (un resumen por ejercicio y día): `migrate` lo pasa a `sets`
    val sets: List<SetLog> = emptyList(),  // registro de fuerza, serie a serie
    val reminderHour: Int? = null,  // recordatorio diario a esa hora; null = apagado (se activa a propósito)
    val swaps: List<ExerciseSwap> = emptyList(),  // ejercicios cambiados por otros del mismo patrón (Library.kt)
    val moves: List<SessionMove> = emptyList(),  // sesiones movidas a otro día de su semana (Planner.kt)
    val routines: List<Routine> = emptyList(),  // rutinas propias asignadas a días (Routines.kt)
    val customExercises: List<CustomExercise> = emptyList(),  // ejercicios creados por el usuario (Library.kt)
    val equipment: List<String> = emptyList(),  // el material que tiene (etiquetas de EQUIPMENT); vacío: sin indicar
    val workouts: List<FreeWorkout> = emptyList(),  // entrenos libres, uno por día (Planner.applyWorkouts)
    val measurements: List<BodyMeasure> = emptyList(),  // medidas corporales apuntadas a mano (Training.kt)
    val ownSessions: List<OwnSession> = emptyList(),  // sesiones propias de resistencia (OwnSessions.kt)
    val activities: List<OwnActivity> = emptyList(),  // actividades importadas de un archivo o grabadas con el móvil (Activities.kt)
    val gear: List<Gear> = emptyList(),  // zapatillas y bicis; el primero de cada deporte sin retirar es el que está en uso (Gear.kt)
    val gearUses: List<GearUse> = emptyList(),  // las actividades apuntadas a cada material: permanente
    val badges: Map<String, String> = emptyMap(),  // medalla ganada → fecha (Badges.kt)
    val fieldTests: List<FieldTest> = emptyList(),  // resultados de los tests de campo: ritmos, pulsos y vatios (FieldTests.kt)
    val efforts: Map<String, String> = emptyMap(),  // id de la carrera → cómo le fue (EFFORTS): quien empieza, sin test
)

/**
 * Adapta datos guardados con un formato anterior. v1 → v2: añade los datos de salud del móvil (vacíos). v2 → v3: cada
 * resumen de `lifts` pasa a una serie por cada una que apuntó. También con v3: un móvil sin actualizar aún sincroniza lifts.
 * v3 → v4: añade `garmin` (vacío). Sube para que un dispositivo sin actualizar no sincronice: descartaría `garmin` al
 * leerlo (ignoreUnknownKeys) y lo borraría también en los demás al subir su copia. v4 → v5: añade `swaps` (vacío), por
 * lo mismo. v5 → v6: añade `moves` (vacío), por lo mismo. v6 → v7: añade `routines` (vacío), por lo mismo. v7 → v8: añade
 * `customExercises` (vacío), por lo mismo. v8 → v9: añade `equipment` (vacío), por lo mismo. v9 → v10: añade `workouts`,
 * `measurements` y `ownSessions` (vacíos), el tipo de cada serie y las superseries de las rutinas, por lo mismo.
 * v10 → v11: añade `activities`, `gear`, `gearUses` y `badges` (vacíos) y más datos de salud por día, por lo mismo.
 * v11 → v12: añade el objetivo sin plan (`GoalKind.OWN`) y `fieldTests` y `efforts` (vacíos): un móvil sin actualizar no sabría leerlos.
 */
fun migrate(data: AppData): AppData = migrateSchema(data).let {
    if (it.goal?.kind == GoalKind.HEALTH) it.copy(goal = it.goal.copy(kind = GoalKind.FITNESS)) else it
}.withRenamedExercises().plausible()

/** Ejercicios que cambian de nombre: lo apuntado con el viejo sigue siendo suyo (series, rutinas, entrenos y cambios). */
private val RENAMED_EXERCISES = mapOf("Subida a cajón alto" to "Subida a cajón")  // 2026-11-19: «alto» invitaba a más de 46 cm

private fun AppData.withRenamedExercises(): AppData {
    fun n(s: String) = RENAMED_EXERCISES[s] ?: s
    fun List<RoutineExercise>.fix() = map { it.copy(name = n(it.name)) }
    return copy(sets = sets.map { it.copy(exercise = n(it.exercise)) }, routines = routines.map { it.copy(exercises = it.exercises.fix()) },
        workouts = workouts.map { it.copy(name = if (it.name == OLD_NO_ROUTINE_NAME) NO_ROUTINE_NAME else it.name, exercises = it.exercises.fix()) })
}

/** Lo empezado sin rutina antes de la decisión 3 (2026-12-09), o en un dispositivo sin actualizar, se guardó con este nombre. */
private const val OLD_NO_ROUTINE_NAME = "Entreno libre"  // nombre antiguo: migrate lo cambia

private fun migrateSchema(data: AppData): AppData = when {
    data.schema >= SCHEMA && data.lifts.isEmpty() -> data
    else -> {
        val logged = data.sets.map { it.date to it.exercise }.toSet()
        val converted = data.lifts.filter { (it.date to it.exercise) !in logged }
            .flatMap { l -> (1..l.sets).map { SetLog(l.date, l.exercise, it, l.weightKg, l.reps) } }
        data.copy(schema = SCHEMA, lifts = emptyList(), sets = data.sets + converted)
    }
}
