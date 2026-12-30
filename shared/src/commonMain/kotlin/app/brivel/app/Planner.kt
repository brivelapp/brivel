package app.brivel.app

// Un solo motor para todos los objetivos (docs/VISION.md §6): el objetivo decide la periodización (sin fecha o hacia una
// carrera) y la app recibe siempre la misma forma de plan. Reutiliza el motor portado sin reescribirlo.

import app.brivel.engine.CARDIO
import app.brivel.engine.Day
import app.brivel.engine.DayState
import app.brivel.engine.Done
import app.brivel.engine.Goal
import app.brivel.engine.HealthCardio
import app.brivel.engine.HealthProfile
import app.brivel.engine.HealthStrength
import app.brivel.engine.Planned
import app.brivel.engine.Profile
import app.brivel.engine.buildTest
import app.brivel.engine.RaceStrength
import app.brivel.engine.RaceStrengthItem
import app.brivel.engine.Session
import app.brivel.engine.WEEKDAYS
import app.brivel.engine.ScreeningResult
import app.brivel.engine.screen
import app.brivel.engine.WeekPlan
import app.brivel.engine.WeekStep
import app.brivel.engine.adjustDay
import app.brivel.engine.alternatives
import app.brivel.engine.effortNote
import app.brivel.engine.equivalentMinutes
import app.brivel.engine.isoWeek
import app.brivel.engine.matchDay
import app.brivel.engine.phaseFor
import app.brivel.engine.plan
import app.brivel.engine.plusDays
import app.brivel.engine.nextStep
import app.brivel.engine.stepHistory
import app.brivel.engine.weeksSince
import app.brivel.engine.proposeDay
import app.brivel.engine.watchReadiness
import app.brivel.engine.pyRound
import app.brivel.engine.readiness
import app.brivel.engine.hrvStatus
import app.brivel.engine.weekWithHistory
import app.brivel.engine.weekday
import app.brivel.intervals.dayState
import app.brivel.intervals.num
import app.brivel.intervals.str
import app.brivel.intervals.fillPhysiology
import app.brivel.intervals.watchSessions
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Un paso de una sesión, ya listo para mostrar. */
@Serializable
data class Step(val name: String, val reps: Int, val minutes: Double, val intensityZone: String, val restMinutes: Double?,
                val detail: String?, val target: String?, val meters: Int? = null,  // meters: natación con CSS
                // «4×400 m», «2 min 30 s», «30 s» (Formats.kt)
                val lengthText: String = (if (reps > 1) "$reps×" else "") + (meters?.let { "$it m" } ?: minutesText(minutes)))

/** Una sesión del plan, de fuerza o de resistencia, con nombre llano y su nombre técnico. */
@Serializable
data class PlanItem(
    val sport: String,
    val kind: String,
    val title: String,
    val hint: String,
    val technicalName: String,
    val durationMin: Int,
    val steps: List<Step>,
    val exercises: List<String>,
    val notes: String?,
    val alternatives: List<PlanItem>,
    val chosen: Boolean,  // la eligió el usuario en lugar de la planificada
    val slot: String,  // deporte de la sesión planificada que ocupa (para el calendario del reloj)
    val movedFrom: String? = null,  // la movió el usuario desde ese día
    val target: String? = null,  // la cifra de la parte principal («5:33-6:17 /km», «134-180 W»), en grande; null sin datos
    val targetNote: String? = null,  // el techo de pulso de las suaves cuando la cifra es de ritmo o vatios
    val testKind: String? = null,  // un test de campo: talk / threshold / ftp / lthr (el resultado se apunta en FieldTests.kt)
    val doneMin: Int? = null,  // minutos de la actividad que cuenta por esta sesión (reloj, móvil o grabada en Brivel)
    val doneDetail: String? = null,  // sus km, ritmo y pulso; con ellos se enseña lo hecho en vez de lo planificado
    val doneId: String? = null,  // la actividad que cuenta por esta sesión: con ella se abre su detalle
    val doneNote: String? = null,  // su subtítulo («a las 08:30 · Garmin Forerunner»), el mismo de una hecha fuera del plan
    @Transient internal val session: Session? = null,  // la web recibe la pantalla en JSON: lo interno no sale
    @Transient internal val healthStrength: HealthStrength? = null,
    @Transient internal val raceStrength: RaceStrength? = null,
    @Transient internal val rotatedFrom: Map<String, String> = emptyMap(),  // variante puesta por la rotación → ejercicio del plan
    @Transient internal val linked: Set<Int> = emptySet(),  // posiciones de `exercises` en superserie con la anterior
) {
    val isStrength: Boolean get() = sport == "strength"
}

/** Un motivo con su etiqueta de evidencia separada. */
@Serializable
data class Reason(val text: String, val evidence: String?)

@Serializable
data class MatchView(val text: String, val counts: Boolean)

@Serializable
data class DayView(
    val date: String,
    val weekday: String,
    val isToday: Boolean,
    val isPast: Boolean,
    val items: List<PlanItem>,
    val note: String?,
    val availableMin: Int?,  // día disponible que el motor deja de descanso extra: se puede recuperar
    val reasons: List<Reason>,
    val adjustments: List<Reason>,  // ajustes por cómo estás hoy (fatiga, sueño, HRV o tus respuestas)
    val matches: List<MatchView>,
    val doneSports: Set<String>,
    val phase: String?,
)

data class WeekView(
    val monday: String,
    val days: List<DayView>,
    val activeMinutes: Int,  // minutos moderados equivalentes (OMS)
    val strengthDays: Int,
    val warnings: List<String>,
    val info: List<String>,
    val step: WeekStep?,  // sin fecha: bloque, semana de subida o de descarga y dosis
    val changed: Boolean,
    val minutesNote: String? = null,  // WeekPlan.minutesNote: está en warnings o info, y Hoy no la repite
)

private val RACE_SPORTS = setOf("running", "cycling", "swimming_pool")

/** La sesión `slot` del día `from` se hace el día `to`, de la misma semana. Solo esa vez: la semana tipo no cambia. */
@Serializable
data class SessionMove(val from: String, val slot: String, val to: String)

fun mondayOf(date: LocalDate): LocalDate = date.plusDays(-(date.dayOfWeek.isoDayNumber - 1))

/** Calcula el plan de cualquier semana con los datos guardados en el móvil. */
/**
 * Cómo estabas un día pasado según el reloj o el móvil: solo depende de sus datos hasta ese día. Rehacerlo para las
 * 26 semanas de softDays costaba cientos de ms en la web tras cada cambio (UX-R10W-001), así que se guarda mientras
 * los datos del reloj sean los mismos objetos (deviceData los reutiliza). Desde el hilo principal, como BrivelApp.
 */
private class PastStates(val cache: IntervalsCache) { val byDay = HashMap<LocalDate, String?>() }
private var pastStates: PastStates? = null

private fun pastWatchReadiness(c: IntervalsCache, d: LocalDate): String? {
    val memo = pastStates?.takeIf { it.cache === c } ?: PastStates(c).also { pastStates = it }
    return memo.byDay.getOrPut(d) {
        val day = d.toString()
        runCatching {
            watchReadiness(dayState(c.wellness.filter { (it["id"].str() ?: "") <= day },
                c.activities.filter { (it["start_date_local"].str() ?: "").take(10) <= day }, d)).first
        }.getOrNull()
    }
}

class Planner(private val data: AppData, private val today: LocalDate,
              /** Planes de semana ya calculados, que `BrivelApp` conserva entre cambios de datos: mover una sesión no cambia el plan. */
              private val plans: MutableMap<Any, Any> = HashMap()) {
    private val profile = data.profile ?: UserProfile()
    private val goal = data.goal

    /**
     * Cuestionario de salud del ACSM, si existe. Decisión 2026-10-21 (docs/CUMPLIMIENTO.md): las apps no lo preguntan,
     * el aviso de salud lo sustituye; el motor aplica el tope si algún día hay respuestas.
     */
    val screening: ScreeningResult? = profile.screening?.let { screen(it) }
    private val intensityCap = screening?.intensityCap ?: "vigorous"
    private val cache = data.deviceData(today)

    /** Fisiología de intervals.icu (LTHR, FC máx., CSS…) si está vinculado. */
    private val intervalsPhysiology: Profile? = cache?.let {
        fillPhysiology(Profile(activeSports = listOf("running", "cycling")), it.athlete)
    }
    /** Quien empieza aprende su ritmo suave de sus carreras: tras cada una, Hoy pregunta cómo le fue (FieldTests.kt). */
    internal val learnsEasyPace: Boolean = profile.level == "beginner" && "running" in profile.cardio &&
        goal != null && goal.kind != GoalKind.OWN && data.latestTest("running", "threshold") == null && intervalsPhysiology?.runPace == null
    internal val activities = cache?.activities ?: emptyList()
    val physiology: Profile? = intervalsPhysiology.withTests(data, if (learnsEasyPace) data.learnedEasyPace(activities, today) else null)

    /**
     * El test que toca en cada deporte (id del catálogo): cuando falta el dato que da o el último tiene más de 10
     * semanas [Práctica: cada 8 a 12]. Quien empieza no hace test de carrera: su ritmo sale de sus carreras fáciles. En
     * bici, el de 20′ si sus salidas traen potencia.
     */
    internal val neededTests: Map<String, String> by lazy {
        val old = today.plusDays(-70).toString()
        fun due(t: FieldTest?) = t == null || t.date < old
        val known = intervalsPhysiology
        val thr = data.latestTest("running", "threshold")
        val running = when {
            thr != null -> "R-TEST-LTHR".takeIf { due(thr) }
            known?.runPace != null -> null
            profile.level == "beginner" -> null
            else -> "R-TEST-LTHR"
        }
        val ftp = data.latestTest("cycling", "ftp")
        val bikeHr = data.latestTest("cycling", "lthr")
        val cycling = when {
            data.hasPowerMeter() && ftp != null -> "C-TEST-FTP".takeIf { due(ftp) }
            data.hasPowerMeter() && known?.ftp != null -> null
            data.hasPowerMeter() -> "C-TEST-FTP"
            bikeHr != null -> "C-TEST".takeIf { due(bikeHr) }
            known?.lthrFor("cycling") != null -> null
            else -> "C-TEST"
        }
        listOfNotNull(running?.let { "running" to it }, cycling?.let { "cycling" to it }).toMap()
    }

    /**
     * Base de fuerza para los saltos de caída: 1RM estimado de sentadilla (últimos 6 meses) de 1,5 veces su peso o más,
     * con el peso apuntado o el de la báscula [Práctica: NSCA, manual CSCS cap. 18]. Sin datos, no.
     */
    private val strengthBase: Boolean by lazy {
        val weight = data.measurements.filter { it.kind == "weight" }.maxByOrNull { it.date }?.value
            ?: cache?.wellness?.lastOrNull { it["weight"].num() != null }?.get("weight").num() ?: return@lazy false
        val from = today.plusDays(-182).toString()
        val squat = data.sets.filter { it.date >= from && exerciseInfo(it.exercise, data.customExercises)?.pattern == "sentadilla" }
            .mapNotNull { s -> s.weightKg?.let { e1rm(it, s.reps) } }.maxOrNull()
        squat != null && squat >= 1.5 * weight
    }

    /** Estado de hoy (carga, HRV, sueño) si hay datos de intervals.icu. */
    val state: DayState? by lazy { remembered("state", cache, today) { cache?.let { runCatching { dayState(it.wellness, it.activities, today) }.getOrNull() } } }

    /** Hay señales de recuperación de hoy (VFC o sueño): si no, se preguntan las tres cosas aunque haya datos del móvil. */
    val hasRecoverySignals: Boolean by lazy { state?.let { s ->
        hrvStatus(s.hrvHistory) != null || s.sleepScore != null || (s.sleepHours != null && s.usualSleepHours != null)
    } == true }

    private val feltToday: String? = data.readiness[today.toString()]?.let { readiness(it.sleep, it.energy, it.soreness) }
        ?.takeIf { it != "normal" }

    /** Series que cuentan por día, de las últimas versiones de cada serie; una vez por Planner (antes, una por día de la semana). */
    private val countedSetsByDay: Map<String, Int> by lazy { latestSets(data.sets).filter { it.counts() }.groupingBy { it.date }.eachCount() }

    // Lo hecho por día y los días cuya fuerza hecha sale solo de las series apuntadas; solo se calcula al pedir una semana
    private val doneAndSetDays: Pair<Map<String, List<Done>>, Set<String>> by lazy {
        val strengthFromSets = mutableSetOf<String>()
        val all = (cache?.let { watchSessions(it.activities) } ?: emptyMap()).mapValues { it.value.toMutableList() }
            .toMutableMap()
        for (m in data.manualDone) all.getOrPut(m.date) { mutableListOf() } += Done(m.sport, "manual")
        // Apuntar lo levantado también cuenta como fuerza hecha ese día, aunque no se pulse "hecha"
        for (date in data.sets.map { it.date }.toSet()) {
            val day = all.getOrPut(date) { mutableListOf() }
            if (day.none { it.sport == "strength" }) {
                day += Done("strength", "manual")
                strengthFromSets += date
            }
        }
        all to strengthFromSets
    }
    private val done: Map<String, List<Done>> get() = doneAndSetDays.first
    private val strengthFromSets: Set<String> get() = doneAndSetDays.second

    fun raceGoal(): Goal? = goal?.race?.takeIf { goal.kind == GoalKind.RACE }?.let {
        val main = LocalDate.parse(it.date)
        Goal(it.name, it.sport, main, it.priority, it.distanceKm, it.trail,
            secondary = goal.otherRaces.map { r -> Goal(r.name, r.sport, LocalDate.parse(r.date), r.priority, r.distanceKm, r.trail) }
                .filter { r -> r.date < main })
    }

    // ------------------------------------------------------------ sin fecha (ponerse en forma, fuerza, salud)

    private val healthProfile: HealthProfile by lazy {
        val ph = physiology
        HealthProfile(
            goal = if (goal?.kind == GoalKind.STRENGTH) "strength" else "fitness",
            days = profile.days.filterValues { it > 0 },
            strength = profile.strength,
            cardio = profile.cardio.filter { it in CARDIO }.ifEmpty { listOf("walking") },
            level = profile.level,
            age = profile.birthYear?.let { today.year - it },
            intensityCap = intensityCap,
            lthr = ph?.lthr, maxHr = ph?.maxHr, css = ph?.css, lthrBySport = ph?.lthrBySport ?: emptyMap(),
            runPace = ph?.runPace, ftp = ph?.ftp, easyPace = ph?.easyPace, easyPaceSlow = ph?.easyPaceSlow,
        )
    }

    private val blockStart: LocalDate = data.blockStart?.let { LocalDate.parse(it) } ?: mondayOf(today)

    private val changes = data.weekChanges.mapValues { (_, c) -> c.steps() }

    // Las semanas terminadas se reconstruyen una vez (bloques flexibles, §4): la última es la de hoy
    private val history: List<WeekStep> by lazy {
        remembered("history", healthProfile, blockStart, done, today, changes, data.readiness, cache) {
            stepHistory(healthProfile, blockStart, done, weeksSince(blockStart, mondayOf(today)), changes, plan = ::weekPlanOf, softDays = ::softDays)
        }
    }

    /** `weekWithHistory` solo depende de su perfil, su semana, su paso y sus cambios (nunca de lo hecho): se calcula una vez. */
    private fun weekPlanOf(monday: LocalDate, step: WeekStep, steps: List<Pair<Map<String, Int>, LocalDate>>): WeekPlan =
        plans.getOrPut(listOf(healthProfile, monday, step, steps)) { weekWithHistory(healthProfile, monday, step, steps) } as WeekPlan

    /**
     * Lo que dan `inputs` tal como lo dejó el Planner anterior si son iguales (la última vez, sin hash: se compara con
     * `==`, que con los mismos datos es una comparación de referencias). Mover una sesión o marcarla no cambia el estado
     * de hoy ni las semanas ya terminadas, y rehacerlos con todo el historial cuesta decenas de ms en un móvil lento.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> remembered(name: String, vararg inputs: Any?, compute: () -> T): T {
        val key = inputs.toList()
        (plans[name] as? Pair<List<Any?>, T>)?.takeIf { it.first == key }?.let { return it.second }
        return compute().also { plans[name] = key to it }
    }

    /** La semana de ese lunes; las futuras, previstas como si se cumpliera todo y sin días suaves. */
    private fun stepFor(monday: LocalDate): WeekStep {
        val w = weeksSince(blockStart, monday)
        if (w < history.size) return history[w]
        return (history.size..w).fold(history.last()) { s, _ -> nextStep(healthProfile, s, 1.0) }
    }

    /**
     * Días de esa semana que fueron en versión suave: por tus respuestas o, sin ellas, por los datos del reloj o del
     * móvil de ese día (las mismas reglas que en Hoy, `watchReadiness`).
     * shortcut: solo las últimas 26 semanas (cada día rehace el estado con todo el historial); si hiciera falta más,
     * calcular el estado de todos los días de una pasada.
     */
    private fun softDays(monday: LocalDate): Int {
        if (monday < today.plusDays(-182)) return 0
        return (0 until 7).map { monday.plusDays(it) }.filter { it < today }.count { d ->
            val status = data.readiness[d.toString()]?.let { readiness(it.sleep, it.energy, it.soreness) }
                ?: cache?.let { pastWatchReadiness(it, d) }
            status != null && status != "normal"
        }
    }

    private fun healthWeek(monday: LocalDate): WeekView {
        val p = healthProfile
        val step = stepFor(monday)
        val change = data.weekChanges[monday.toString()]
        val plan = weekPlanOf(monday, step, change?.steps() ?: emptyList())
        val rotate = rotates(p.level, p.age, p.intensityCap)
        var slot = 0  // orden de la sesión de fuerza en la semana, según el plan (antes de los ajustes de hoy)
        val days = plan.days.map { d ->
            val mine = slot
            if (d.sessions.any { it is HealthStrength || it is RaceStrengthItem }) slot++
            var sessions: List<Planned> = d.sessions
            var note = d.note
            val adjustments = mutableListOf<Reason>()
            val answers = data.readiness[d.date]
            if (d.date == today.toString()) {
                // Tus respuestas mandan; sin ellas, los datos del reloj o del móvil (sin reloj se te preguntan)
                val watch = if (answers == null) state?.let { watchReadiness(it) } else null
                val status = answers?.let { readiness(it.sleep, it.energy, it.soreness) } ?: watch?.first ?: "normal"
                val (adjusted, adjustNote) = adjustDay(p, sessions, status, monday.isoWeek())
                sessions = adjusted
                if (adjustNote != null) {
                    adjustments += watch?.second?.map { splitEvidence(it).let { (t, e) -> Reason(t, e) } }
                        ?: listOf(Reason(adjustNote, "Inferencia"))
                    note = null
                }
            }
            val items = sessions.map { s ->
                when (s) {
                    is HealthStrength -> strengthItem(s)
                    is HealthCardio -> cardioItem(s.session, alternatives(p, s.session, monday.isoWeek()))
                    is RaceStrengthItem -> raceStrengthItem(s.strength)
                }
            }
            dayView(d.date, d.weekday, applyChoice(d.date, items, step.block, mine, rotate), note, d.availableMin, emptyList(), adjustments, null)
        }
        return WeekView(monday.toString(), days, activeMinutes(days), days.count { d -> d.items.any { it.isStrength } },
            plan.warnings, plan.info, step, plan.changed == true, plan.minutesNote)
    }

    // ------------------------------------------------------------ hacia una carrera

    private fun raceProfile(): Profile {
        val sports = profile.cardio.filter { it in RACE_SPORTS }.ifEmpty {
            listOf(goal?.race?.sport?.takeIf { it in RACE_SPORTS } ?: "running")
        }
        val base = Profile(activeSports = sports, strength = profile.strength,
            restDays = WEEKDAYS.filter { (profile.days[it] ?: 0) == 0 }, dayMinutes = profile.days.filterValues { it > 0 },
            intensityCap = intensityCap)
        val physio = (cache?.let { fillPhysiology(base, it.athlete) } ?: base).withTests(data)!!
        // Natación: el test de CSS si no se sabe; carrera y bici, los de neededTests
        val swim = "S-TEST-CSS".takeIf { "swimming_pool" in physio.activeSports && (physio.css == null || physio.css == 0.0) }
        return physio.copy(testIds = neededTests + listOfNotNull(swim?.let { "swimming_pool" to it }), strengthBase = strengthBase)
    }

    /** El perfil de carrera de ese día con los cambios de su semana ("hoy no puedo", "este día tengo X min"). */
    private fun raceProfileFor(base: Profile, date: LocalDate): Profile {
        val changes = data.weekChanges[mondayOf(date).toString()]?.steps()
            ?.lastOrNull { (_, since) -> date >= since }?.first ?: return base
        val minutes = (profile.days + changes).filterValues { it > 0 }
        return base.copy(restDays = WEEKDAYS.filter { (minutes[it] ?: 0) == 0 }, dayMinutes = minutes)
    }

    private fun raceWeek(monday: LocalDate, raceGoal: Goal): WeekView {
        val base = raceProfile()
        val rp = raceProfileFor(base, if (today > monday) today else monday)
        val sunday = monday.plusDays(6)
        val fromToday = if (sunday >= today) {
            val start = if (today > monday) today else monday
            plan(start, (sunday.toEpochDays() - start.toEpochDays()).toInt() + 1, rp, raceGoal,
                if (start == today) state else null)
        } else emptyList()
        val engineDays: List<Day> = (0 until 7).map { d ->
            val date = monday.plusDays(d)
            when {
                // Tus respuestas de hoy ajustan el día igual que el reloj (sin reloj, con un estado neutro)
                date == today && feltToday != null ->
                    proposeDay(date, rp, raceGoal, (state ?: DayState(ctl = 0.0, atl = 0.0)).copy(feltStatus = feltToday))
                else -> fromToday.firstOrNull { it.date == date.toString() } ?: proposeDay(date, raceProfileFor(base, date), raceGoal)
            }
        }
        // Quien prepara una carrera ya entrena: su nivel no frena la rotación; la edad y el cuestionario de salud, sí
        val rotate = healthProfile.let { rotates("fitness", it.age, it.intensityCap) }
        var slot = 0
        val days = engineDays.map { d ->
            val mine = slot
            if (d.strength != null) slot++
            val items = listOfNotNull(d.main?.let { cardioItem(it, d.alternatives) }, d.strength?.let { raceStrengthItem(it) })
            val reasons = d.reasons.filter { it !in d.adjustments }.map { splitEvidence(it).let { (t, e) -> Reason(t, e) } }
            val adjustments = d.adjustments.map { splitEvidence(it).let { (t, e) -> Reason(t, e) } }
            dayView(d.date, d.weekday, applyChoice(d.date, items, rotationBlock(monday), mine, rotate), null, null, reasons, adjustments, d.phase)
        }
        return WeekView(monday.toString(), days, activeMinutes(days), days.count { d -> d.items.any { it.isStrength } },
            rp.warnings, emptyList(), null, data.weekChanges.containsKey(monday.toString()))
    }

    // ------------------------------------------------------------ tests de campo (FieldTests.kt)

    /**
     * Sin fecha: el test que toca va esta semana en lugar de una sesión de su deporte; la sesión queda como alternativa.
     * Los de 30′ y 20′, en la segunda, tras un rodaje suave [Práctica].
     */
    private fun applyTests(week: WeekView): WeekView {
        if (week.monday != mondayOf(today).toString()) return week
        val tests = neededTests.filterKeys { it in profile.cardio }
        if (tests.isEmpty()) return week
        val physio = (physiology ?: Profile(activeSports = listOf("running"))).copy(intensityCap = intensityCap)
        var days = week.days
        for ((sport, id) in tests) {
            val test = cardioItem(buildTest(id, physio.copy(activeSports = listOf(sport))), emptyList())
            // Solo donde quepa con lo demás de ese día en sus minutos (con los cambios de esta semana)
            fun minutes(d: DayView) = data.weekChanges[week.monday]?.changes?.get(d.weekday) ?: profile.days[d.weekday] ?: 0
            // Nunca en lugar de algo elegido a mano (otra alternativa ese día). Si en ningún día de su deporte cabe, en
            // lugar de otra sesión de cardio de un día que tenga los minutos (una caminata larga del sábado) [Inferencia]
            fun fits(d: DayView, swap: (PlanItem) -> Boolean) = d.date >= today.toString() && d.items.any { swap(it) && !it.chosen } &&
                d.items.filter { !swap(it) }.sumOf { it.durationMin } + test.durationMin <= minutes(d)
            val same = { i: PlanItem -> i.sport == sport }
            val cardio = { i: PlanItem -> !i.isStrength }
            val options = days.filter { fits(it, same) }
            val swap = if (options.isNotEmpty()) same else cardio
            val day = (options.getOrNull(1) ?: options.firstOrNull()) ?: days.firstOrNull { fits(it, cardio) } ?: continue
            days = days.map { d ->
                if (d.date != day.date) return@map d
                var placed = false  // en lugar de una sola sesión de ese día
                val items = d.items.map {
                    when {
                        !swap(it) || it.chosen || placed -> it
                        // Si ese día eligió la sesión de siempre («Cambiar»), queda ella como elegida y el test como alternativa
                        data.choices[d.date]?.get(it.slot) == it.sport -> it.copy(chosen = true, alternatives = listOf(test.copy(slot = it.slot))).also { placed = true }
                        else -> test.copy(slot = it.slot, alternatives = listOf(it.copy(alternatives = emptyList()))).also { placed = true }
                    }
                }
                dayView(d.date, d.weekday, items, d.note, d.availableMin, d.reasons + Reason(TEST_REASON, "Práctica"), d.adjustments, d.phase)
            }
        }
        return week.copy(days = days, activeMinutes = activeMinutes(days))
    }

    // ------------------------------------------------------------ sin plan («Ya tengo mi rutina»)

    /** Sin plan: ninguna sesión de Brivel; los días se llenan con las rutinas, las sesiones propias y los entrenos libres. */
    private fun emptyWeek(monday: LocalDate): WeekView {
        val days = WEEKDAYS.mapIndexed { i, w ->
            dayView(monday.plusDays(i).toString(), w, emptyList(), null, null, emptyList(), emptyList(), null)
        }
        return WeekView(monday.toString(), days, 0, 0, emptyList(), emptyList(), null, false)
    }

    // ------------------------------------------------------------ común

    // Con los mismos datos y el mismo día, cada semana sale igual: Hoy, el mes, el día y la fuerza piden las mismas
    private val weeks = HashMap<LocalDate, WeekView>()

    fun week(monday: LocalDate): WeekView = weeks.getOrPut(monday) { buildWeek(monday) }

    private fun buildWeek(monday: LocalDate): WeekView {
        val race = raceGoal()
        val base = when {
            goal?.kind == GoalKind.OWN -> emptyWeek(monday)
            race != null && race.date >= today -> raceWeek(monday, race)
            else -> applyTests(healthWeek(monday))
        }
        val week = applyWorkouts(moveSessions(applyOwnSessions(applyRoutines(base))))
            .let { w -> zoneLine(w)?.let { w.copy(info = w.info + it) } ?: w }
        val s = screening ?: return week
        return when (s.clearance) {
            // Síntomas con actividad: nada de ejercicio hasta que lo valore un médico
            "stop" -> week.copy(days = week.days.map { it.copy(items = emptyList(), matches = emptyList(), doneSports = emptySet()) },
                activeMinutes = 0, strengthDays = 0, warnings = listOf(s.message) + week.warnings)
            "none" -> week
            else -> week.copy(warnings = listOf(s.message) + week.warnings)
        }
    }

    /** Series de fuerza de la semana por zona del cuerpo y, si empuje y tracción van muy desiguales, el aviso. [Inferencia] */
    private fun zoneLine(week: WeekView): String? {
        val sets = linkedMapOf<String, Int>()
        val byPattern = mutableMapOf<String, Int>()
        for (item in week.days.flatMap { it.items }.filter { it.isStrength }) for (line in item.exercises) {
            val p = prescription(line, item.raceStrength?.dose, data.customExercises) ?: continue
            val pattern = exerciseInfo(exerciseName(line), data.customExercises)?.pattern ?: continue
            val zone = PATTERN_ZONE[pattern] ?: continue
            sets[zone] = (sets[zone] ?: 0) + p.sets
            byPattern[pattern] = (byPattern[pattern] ?: 0) + p.sets
        }
        if (sets.isEmpty()) return null
        val push = (byPattern["empuje horizontal"] ?: 0) + (byPattern["empuje vertical"] ?: 0)
        val pull = (byPattern["tracción horizontal"] ?: 0) + (byPattern["tracción vertical"] ?: 0)
        val uneven = when {
            push >= 2 * pull && push - pull >= 4 -> " Empujas el doble de lo que tiras: añade remos o jalones."
            pull >= 2 * push && pull - push >= 4 -> " Tiras el doble de lo que empujas: añade algún press."
            else -> ""
        }
        return "Fuerza de la semana por zona: " + ZONES.filter { it in sets }.joinToString(", ") { "$it ${seriesText(sets.getValue(it))}" } + "." + uneven
    }

    /**
     * Rutinas propias (Routines.kt): el día asignado, la fuerza de Brivel pasa a ser la rutina; si ese día no tenía
     * fuerza, se añade. Solo desde `since`: lo pasado se queda como estaba.
     */
    private fun applyRoutines(week: WeekView): WeekView {
        if (data.routines.isEmpty()) return week
        val days = week.days.map { d ->
            val routine = data.routines.firstOrNull { r -> weekdayOf(LocalDate.parse(d.date)) in r.days && d.date >= r.since }
                ?: return@map d
            withStrength(d, routineItem(routine, routine.strength(data.customExercises)))
        }
        return week.copy(days = days, strengthDays = days.count { d -> d.items.any { it.isStrength } })
    }

    /**
     * Entrenos libres (FreeWorkout): ese día la fuerza es la que el usuario ha montado; sustituye a la del plan o a la de
     * su rutina, o se añade si no había. Después de mover sesiones: el entreno libre es de su día y no se mueve.
     */
    private fun applyWorkouts(week: WeekView): WeekView {
        if (data.workouts.none { w -> week.days.any { it.date == w.date } }) return week
        val days = week.days.map { d ->
            val w = data.workouts.firstOrNull { it.date == d.date } ?: return@map d
            val r = Routine("", w.name, w.exercises, emptyList(), w.rir, w.date)
            withStrength(d, routineItem(r, r.strength(data.customExercises)).copy(kind = "free", hint = NO_ROUTINE_HINT))
        }
        return week.copy(days = days, strengthDays = days.count { d -> d.items.any { it.isStrength } })
    }

    /**
     * Sesiones propias de resistencia (OwnSessions.kt): el día que toca (su día de la semana desde `since`, o una fecha
     * puesta a mano), sustituye a la sesión de ese deporte del plan; si no había, se añade. Si dos del mismo deporte
     * coinciden, manda la puesta para esa fecha. Antes de mover sesiones: se puede mover como las del plan.
     */
    private fun applyOwnSessions(week: WeekView): WeekView {
        if (data.ownSessions.isEmpty()) return week
        val physio = (physiology ?: Profile(activeSports = listOf("running"))).copy(intensityCap = intensityCap)
        val days = week.days.map { d ->
            val own = data.ownSessions.filter { s -> d.date in s.dates || (weekdayOf(LocalDate.parse(d.date)) in s.days && d.date >= s.since) }
            if (own.isEmpty()) return@map d
            var items = d.items
            for (s in own.sortedBy { d.date in it.dates }.associateBy { it.sport }.values) {
                val item = cardioItem(s.session(physio), emptyList()).copy(title = s.name, hint = "Tu sesión", technicalName = s.name)
                val i = items.indexOfFirst { it.slot == s.sport }
                items = if (i >= 0) items.toMutableList().also { it[i] = item } else items + item
            }
            dayView(d.date, d.weekday, items, d.note.takeIf { items.isEmpty() }, d.availableMin, d.reasons, d.adjustments, d.phase)
        }
        return week.copy(days = days, activeMinutes = activeMinutes(days))
    }

    /** El día con esa sesión como su fuerza: en el sitio de la que tuviera, o añadida. */
    private fun withStrength(d: DayView, item: PlanItem): DayView {
        val i = d.items.indexOfFirst { it.isStrength }
        val items = if (i >= 0) d.items.toMutableList().also { it[i] = item } else d.items + item
        return dayView(d.date, d.weekday, items, d.note.takeIf { items.isEmpty() }, d.availableMin, d.reasons, d.adjustments, d.phase)
    }

    private fun routineItem(r: Routine, s: HealthStrength) = PlanItem(
        sport = "strength", kind = "routine", title = r.name, hint = "Tu rutina", technicalName = r.name,
        durationMin = s.durationMin, steps = emptyList(), exercises = s.exercises, notes = effortNote(r.rir, "gym"),
        alternatives = emptyList(), chosen = false, slot = "strength", session = null, healthStrength = s, raceStrength = null,
        linked = r.exercises.linkedIndexes(),
    )

    /**
     * Las sesiones movidas pasan al día elegido. Se aplica sobre la semana ya calculada, así que vale igual sin fecha y
     * hacia una carrera; si el motor ya no pone esa sesión en el día de origen (cambió la semana), el cambio no hace nada.
     */
    private fun moveSessions(week: WeekView): WeekView {
        if (data.moves.isEmpty()) return week
        val items = week.days.associate { it.date to it.items.toMutableList() }
        val left = mutableMapOf<String, String>()  // día que se queda sin la sesión → día al que fue
        // Primero salen todas de su día y luego entran en el nuevo: así dos sesiones que se intercambian el día caben las
        // dos (R3a P4). Si el día nuevo ya tiene una de ese hueco que no se mueve, la sesión se queda donde estaba
        val taken = data.moves.mapNotNull { m ->
            val from = items[m.from] ?: return@mapNotNull null
            val i = from.indexOfFirst { it.slot == m.slot }
            if (i < 0 || items[m.to] == null) null else Triple(m, i, from.removeAt(i))
        }
        for ((m, i, item) in taken) {
            val to = items.getValue(m.to)
            if (to.any { it.slot == m.slot }) {
                items.getValue(m.from).let { it.add(i.coerceAtMost(it.size), item) }
                continue
            }
            // Elegir una alternativa el día nuevo se guarda con ese día
            to += (if (item.chosen) item else choose(m.to, listOf(item)).single()).copy(movedFrom = item.movedFrom ?: m.from)
            left[m.from] = m.to
        }
        val days = week.days.map { d ->
            val now = items.getValue(d.date)
            if (now == d.items) d
            else dayView(d.date, d.weekday, now, left[d.date]?.let { "La has movido al ${weekdayName(it)}." } ?: d.note.takeIf { now.isEmpty() },
                d.availableMin, d.reasons, d.adjustments, d.phase)
        }
        return week.copy(days = days, strengthDays = days.count { d -> d.items.any { it.isStrength } })
    }

    private fun weekdayName(date: String) = WEEKDAY_LABEL.getValue(weekdayOf(LocalDate.parse(date))).lowercase()

    fun day(date: LocalDate): DayView = week(mondayOf(date)).days.first { it.date == date.toString() }

    private fun activeMinutes(days: List<DayView>): Int = pyRound(days.sumOf { d ->
        d.items.mapNotNull { it.session }.sumOf { equivalentMinutes(it) }
    })

    private fun dayView(date: String, weekday: String, items: List<PlanItem>, note: String?, availableMin: Int?,
                        reasons: List<Reason>, adjustments: List<Reason>, phase: String?): DayView {
        val planned: List<Planned> = items.map { it.planned() }
        // En pantalla, hecha con todas las series o con «La he hecho»: a medias, Hoy dice «Seguir · 1 de 4 series» (R3b C7).
        // La adherencia sí cuenta el trabajo parcial [Inferencia]. Pasado el día, a medias se cierra con lo apuntado (Gabriel,
        // 2026-12-30): nadie vuelve al día siguiente a terminarla
        val due = items.filter { it.isStrength }.sumOf { i -> i.exercises.sumOf { prescription(it, i.raceStrength?.dose, data.customExercises)?.sets ?: 0 } }
        val unfinished = date in strengthFromSets && (countedSetsByDay[date] ?: 0) < if (date < today.toString()) minOf(due, 1) else due
        val matches = matchDay(planned, (done[date] ?: emptyList()).filterNot { unfinished && it.sport == "strength" })
        // Lo hecho sustituye a lo planificado en la tarjeta: cada actividad, en la sesión por la que cuenta
        val left = items.toMutableList()
        for (m in matches) {
            if (m.matched == null || m.done.source != "watch") continue
            val i = left.indexOfFirst { it.doneMin == null && it.planned().sport == m.matched }
            if (i >= 0) left[i] = left[i].copy(doneMin = m.done.minutes, doneDetail = m.done.detail, doneId = m.done.id,
                doneNote = doneSubtitle(false, m.done.start, m.done.origin))
        }
        return DayView(date, weekday, date == today.toString(), date < today.toString(), left, note, availableMin,
            reasons, adjustments, matches.map { MatchView(it.why, it.matched != null) },
            matches.mapNotNull { it.matched }.toSet(), phase)
    }

    /**
     * La alternativa elegida, la variante de cada ejercicio que toca en este bloque (ExerciseGuide.kt) y los ejercicios
     * cambiados en la biblioteca. No rota lo que el usuario ha cambiado o fijado él mismo, ni lo que no puede hacer con
     * su material.
     */
    private fun applyChoice(date: String, items: List<PlanItem>, block: Int, slot: Int, rotate: Boolean): List<PlanItem> = choose(date, items).map {
        if (!it.isStrength) return@map it
        val keep = data.swaps.map { s -> s.original }.distinct().filter { o ->
            data.swaps.filter { s -> s.original == o && s.since <= date }.maxByOrNull { s -> s.since }?.replacement != null
        }.toSet()
        val (lines, from) = if (!rotate) it.exercises to emptyMap() else rotateLines(it.exercises, block, slot, keep) { name ->
            data.equipment.isEmpty() || exerciseCard(name)?.let { c -> doable(c, data.equipment) } == true
        }
        val notes = listOfNotNull(it.notes, ROTATION_NOTE.takeIf { from.isNotEmpty() }).joinToString(" ").ifEmpty { null }
        it.copy(exercises = swapLines(lines, data.swaps, date), notes = notes, rotatedFrom = from)
    }

    /** La alternativa elegida pasa a ser la sesión del día; la planificada queda entre las alternativas. */
    private fun choose(date: String, items: List<PlanItem>): List<PlanItem> {
        val picks = data.choices[date] ?: return items
        return items.map { item ->
            val chosenSport = picks[item.sport] ?: return@map item
            val alt = item.alternatives.firstOrNull { it.sport == chosenSport } ?: return@map item
            alt.copy(chosen = true, slot = item.slot,
                alternatives = listOf(item.copy(alternatives = emptyList())) + item.alternatives.filter { it !== alt })
        }
    }

    private fun PlanItem.planned(): Planned = when {
        session != null -> HealthCardio(session.also { if (it.equivalentMin == null) it.equivalentMin = pyRound(equivalentMinutes(it)) })
        healthStrength != null -> healthStrength
        else -> RaceStrengthItem(raceStrength!!)
    }

    private fun cardioItem(s: Session, alts: List<Session>): PlanItem {
        val test = TEST_TITLE[s.id]
        val (plain, hint) = test?.let { it.first to it.second } ?: PLAIN_SESSION[s.type] ?: (s.name to s.goal)
        val title = if (test != null) plain else SPORT_TITLE[s.sport to s.type] ?: plain
        // La cifra que manda: la de la parte más larga de la sesión
        val target = s.blocks.maxByOrNull { it.reps * it.minutes }?.let { s.targets[it.zone] }
        val note = s.hrCap?.takeIf { target != null && !target.endsWith("ppm") }?.let { "y por debajo de $it ppm" }
        return PlanItem(
            target = target, targetNote = note, testKind = test?.third,
            sport = s.sport, kind = s.type, title = title, hint = hint, technicalName = s.name, durationMin = s.durationMin,
            steps = s.blocks.map { Step(it.block, it.reps, it.minutes, it.zone, it.restMinutes, it.detail, s.targets[it.zone], it.meters) },
            exercises = emptyList(), notes = "${s.ifBad} ${s.ifGood}",
            alternatives = alts.map { cardioItem(it, emptyList()) }, chosen = false, slot = s.sport,
            session = s, healthStrength = null, raceStrength = null,
        )
    }

    private fun strengthItem(s: HealthStrength) = PlanItem(
        sport = "strength", kind = "strength", title = "Fuerza", hint = PLAIN_SESSION["strength"]!!.second,
        technicalName = "Fuerza", durationMin = s.durationMin, steps = emptyList(), exercises = s.exercises,
        notes = listOfNotNull(warmup(s.exercises), s.notes).joinToString(" "),
        alternatives = emptyList(), chosen = false, slot = "strength", session = null, healthStrength = s, raceStrength = null,
    )

    private fun raceStrengthItem(s: RaceStrength) = PlanItem(
        sport = "strength", kind = "strength", title = "Fuerza", hint = s.dose, technicalName = "Fuerza",
        durationMin = s.durationMin, steps = emptyList(), exercises = s.exercises,
        notes = "${warmup(s.exercises)} Hazla ${s.order}.", alternatives = emptyList(), chosen = false, slot = "strength",
        session = null, healthStrength = null, raceStrength = s,
    )

    /** Fase del plan de carrera hoy, o null sin carrera. */
    fun racePhase(): String? = raceGoal()?.let { phaseFor(today, it, null).first }

    companion object {
        val PHASE_LABEL = mapOf("base_early" to "Base inicial", "base" to "Base", "build" to "Construcción",
            "peak" to "Afinando", "taper" to "Puesta a punto")
        fun weekdayOf(date: LocalDate): String = date.weekday()
    }
}

/** Lo que se dice en la sesión cuando la rotación ha puesto alguna variante. */
const val ROTATION_NOTE = "Este bloque de cuatro semanas, algunos ejercicios son variantes del mismo tipo para variar el estímulo; " +
    "si prefieres el de siempre, pulsa el ejercicio y vuelve al del plan."

/**
 * Qué hacer en los 10 minutos de calentamiento que ya cuenta la sesión, según lo que se trabaja ese día.
 * [Práctica: calentamiento general, movilidad dinámica y series de aproximación; NSCA, Haff y Triplett 2016]
 */
fun warmup(exercises: List<String>): String {
    val zones = exercises.mapNotNull { LIBRARY[exerciseName(it)]?.pattern?.let { p -> PATTERN_ZONE[p] } }.toSet()
    val drills = buildList {
        if ("pierna" in zones) { add("balanceo de pierna adelante y atrás"); add("zancada con codo al pie") }
        if (zones.any { it in setOf("pecho", "espalda", "hombro", "brazos") }) { add("círculos de brazos"); add("rotación torácica en cuadrupedia") }
        if (isEmpty()) add("gato-camello")
    }
    return "Calentamiento (10 min): 3–5 min de cardio suave, ${drills.joinToString(", ")} y una o dos series ligeras del primer ejercicio."
}
