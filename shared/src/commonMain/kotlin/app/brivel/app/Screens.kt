package app.brivel.app

// Lo que muestra cada apartado, calculado una vez para Android e iOS (docs/VISION.md §5): las dos apps solo pintan.

import app.brivel.engine.plusDays
import app.brivel.engine.FLOOR_AEROBIC
import app.brivel.engine.YOUTH_AEROBIC
import app.brivel.engine.equivalentMinutes
import app.brivel.engine.RACE_DISTANCES
import app.brivel.engine.danielsTime
import app.brivel.engine.fmt
import app.brivel.engine.pyRound
import app.brivel.engine.TrainingState
import app.brivel.engine.trainingStatus
import app.brivel.engine.vdot
import app.brivel.engine.weekday
import app.brivel.intervals.HEALTH_ACTIVITY_SPORTS
import app.brivel.intervals.date
import app.brivel.intervals.num
import app.brivel.intervals.nums
import app.brivel.intervals.str
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.sqrt

/** "Viernes 23 de octubre". */
fun dateLabel(date: String): String {
    val d = LocalDate.parse(date)
    return "${WEEKDAY_LABEL[d.weekday()]} ${d.day} de ${MONTH_LABEL[d.month.number - 1]}"
}

// ---------------------------------------------------------------- Hoy

/** Color de la tarjeta de estado: bien, con cuidado (ajuste o mucha fatiga) o descanso. */
enum class Tone { OK, CAUTION, REST }

/** Un día de la semana en Hoy: hecho, planificado o libre. */
@Serializable
data class WeekDot(val letter: String, val date: String, val isToday: Boolean, val planned: Boolean, val done: Boolean)

@Serializable
data class TodayScreen(
    val dateLabel: String,
    val goalLine: String?,  // "Maratón de Valencia · en 6 semanas · Base" o "Bloque 2 · semana 3 de 4"
    val headline: String,  // tu cuerpo hoy en una frase, salida de la misma decisión que la sesión
    val headlineDetail: List<Reason>,
    // «Tu cuerpo hoy» (Gabriel, 2026-12-29, tras Nicklas: «hay mucha información»): una línea con cómo estás o cómo va el
    // plan. `stateDetail` va a la vista: solo lo que cambia el día (el ajuste, «Hoy no puedo», el descanso). El porqué de
    // siempre va en `why`, detrás de «Por qué», y con sesión nunca está vacío (UX-R01-001)
    val stateTitle: String,
    val stateDetail: List<Reason>,
    val tone: Tone,
    val day: DayView,
    val weekLine: String,  // "Esta semana: 80 min de actividad y fuerza 2 días"
    val meetsWho: Boolean,
    val weekMinutes: Int,
    val strengthDays: Int,
    val weekDots: List<WeekDot>,
    val warnings: List<String>,
    val info: List<String>,
    val askReadiness: Boolean,  // sin reloj vinculado: tres preguntas para ajustar el día, dentro de «Tu cuerpo hoy»
    val readinessNote: String = "",  // para qué sirven las preguntas, lo respondido o por qué no hacen falta hoy (UX-R01-002)
    val readinessAnswers: Readiness? = null,  // lo respondido hoy: «Cambiar mis respuestas» parte de ahí (UX-R03A-012)
    val linked: Boolean,
    val goalFinished: Boolean,  // la carrera ya pasó: toca elegir objetivo otra vez
    val garminNote: String? = null,  // el plan se adapta en parte con datos de Garmin (atribución obligatoria)
    val noPlan: Boolean = false,  // «Ya tengo mi rutina»: sin sesiones de Brivel, solo las tuyas
    val strengthDone: Int = 0,  // días de esta semana con fuerza hecha (sin plan, frente a los 2 de la OMS)
    val strengthLine: String = "",  // con plan: la fuerza hecha frente a la planificada y al mínimo de 2 días
    val nextRoutine: String? = null,  // sin plan y sin rutina hoy: «Mañana, Torso» o «El viernes, Torso»
    val outside: List<DoneActivity> = emptyList(),  // lo hecho hoy que no cuenta por ninguna sesión: su misma tarjeta, con su detalle
    val rateRun: RunToRate? = null,  // quien empieza: ¿cómo fue su última carrera? (de ahí sale su ritmo suave)
    // «Cardio 40 de 160 min»: lo hecho frente a lo que el plan pone esta semana, en las dos cifras minutos equivalentes
    // de las sesiones de cardio (Gabriel, 2026-11-26: «un objetivo coherente con el plan establecido»). Sin plan, la OMS
    val weekTarget: Int = FLOOR_AEROBIC,
    val weekDone: Int = 0,
    val why: List<Reason> = emptyList(),
    val figures: List<TodayFigure> = emptyList(),  // la semana en cifras: cardio, fuerza y mañana; vacía sin plan
    val briefs: Map<String, String> = emptyMap(),  // por sesión (slot): sus ejercicios en una línea, con el nombre corto
)

/** Una cifra de Hoy: «Cardio», «0 min», «de 176». `spoken`: entera, para el lector de pantalla. */
@Serializable
data class TodayFigure(val label: String, val value: String, val note: String, val spoken: String)

/** La carrera de hoy o de ayer que falta valorar (EFFORTS), con lo que lleva aprendido Brivel. */
@Serializable
data class RunToRate(val id: String, val question: String, val detail: String, val note: String,
    val source: String? = null)  // «Garmin [modelo]» si la carrera llegó de Garmin: sus normas piden decirlo bajo el título

private fun runToRate(data: AppData, planner: Planner, today: LocalDate): RunToRate? {
    if (!planner.learnsEasyPace) return null
    val yesterday = today.plusDays(-1).toString()
    val runs = recentRuns(planner.activities, today)
    val run = runs.firstOrNull() ?: return null
    val id = run.runId() ?: return null
    val date = run["start_date_local"].str()?.take(10) ?: return null
    if (date < yesterday || id in data.efforts) return null
    val easy = runs.count { data.efforts[it.runId()] == "easy" }
    val km = app.brivel.engine.fmt((run["distance"].num() ?: 0.0) / 1000, 1).replace('.', ',')
    return RunToRate(id, "¿Cómo fue tu carrera de ${if (date == today.toString()) "hoy" else "ayer"}?",
        "$km km a ${app.brivel.engine.paceText(run.runPace())} /km",
        "Fácil es ligero: podrías haber seguido mucho más rato. " + if (easy < EASY_RUNS)
            "Con $EASY_RUNS carreras fáciles, tus rodajes llevarán ritmo en min/km. Llevas $easy."
        else "Con lo que contestes, Brivel ajusta tu ritmo suave.", run["brivel_source"].str())
}

fun buildToday(data: AppData, today: LocalDate, planner: Planner = Planner(data, today)): TodayScreen {
    val week = planner.week(mondayOf(today))
    val day = week.days.first { it.isToday }
    val race = data.goal?.race?.takeIf { data.goal.kind == GoalKind.RACE }
    val goalFinished = race != null && LocalDate.parse(race.date) < today
    val noPlan = data.goal?.kind == GoalKind.OWN
    val goalLine = when {
        data.goal == null || noPlan -> null
        race != null && !goalFinished -> {
            val days = today.daysUntil(LocalDate.parse(race.date))
            val left = when {
                days == 0 -> "hoy"
                days < 14 -> "en $days días"
                else -> "en ${days / 7} semanas"
            }
            listOfNotNull(race.name, left, planner.racePhase()?.let { Planner.PHASE_LABEL[it] }).joinToString(" · ")
        }
        week.step != null -> "${goalLabel(data.goal)} · ${stepLabel(week.step).replaceFirstChar { it.lowercase() }}"
        else -> goalLabel(data.goal)
    }
    val (headline, detail) = if (noPlan) ownHeadline(day, planner) else headline(day, planner)
    val form = detail.firstOrNull()?.takeIf { it.evidence == null && day.adjustments.isEmpty() && day.items.isNotEmpty() }
    val tone = when {
        day.adjustments.isNotEmpty() || form?.text == HEAVY_FATIGUE -> Tone.CAUTION
        day.items.isEmpty() -> Tone.REST
        else -> Tone.OK
    }
    val strength = week.strengthDays
    val strengthDone = week.days.count { "strength" in it.doneSports }
    val weekTarget = if (noPlan) weeklyTarget(data, today) else cardioMinutes(week.days, onlyDone = false)
    val weekDone = cardioMinutes(week.days, onlyDone = true)
    val answers = data.readiness[today.toString()]
    val skipped = !noPlan && day.items.isEmpty() && data.weekChanges[week.monday]?.changes?.get(day.weekday) == 0
    // «Tu cuerpo hoy»: el ajuste; «Hoy no puedo» con adónde fue cada sesión; o, con sesión, una línea con cómo estás o cómo
    // va el plan, y el porqué aparte. Sin plan, como antes (sin tarjeta si no hay nada)
    val normal = !noPlan && !skipped && day.adjustments.isEmpty() && day.items.isNotEmpty()
    val askReadiness = !noPlan && !planner.hasRecoverySignals && answers == null && day.items.isNotEmpty()
    val (stateTitle, stateDetail) = when {
        noPlan || day.adjustments.isNotEmpty() -> (form?.text ?: headline) to (if (form != null) detail - form else detail)
        skipped -> skippedToday(data, today, week)
        day.items.isEmpty() -> headline to detail
        else -> (form?.text?.substringBefore(":")?.removeSuffix(".") ?: planLine(week.step, planner.racePhase())) to emptyList()
    }
    val why = if (!normal) emptyList() else (listOfNotNull(form?.takeIf { ":" in it.text }) + day.reasons + listOfNotNull(week.step?.let(::stepReason)))
        .ifEmpty { listOf(sportWhy(week, day, weekDone, weekTarget)) } + listOfNotNull(Reason(READINESS_ASK, null).takeIf { askReadiness })
    return TodayScreen(
        dateLabel = dateLabel(today.toString()),
        goalLine = goalLine, headline = headline, headlineDetail = detail, day = day,
        stateTitle = stateTitle, stateDetail = stateDetail, tone = tone,
        weekMinutes = week.activeMinutes, strengthDays = strength,
        weekDots = week.days.map { d ->
            WeekDot(WEEKDAY_SHORT[d.weekday] ?: d.weekday.take(1), d.date, d.isToday, d.items.isNotEmpty(), d.doneSports.isNotEmpty())
        },
        weekLine = "Esta semana: ${week.activeMinutes} min de actividad y fuerza $strength ${if (strength == 1) "día" else "días"}",
        meetsWho = week.activeMinutes >= weeklyTarget(data, today) && strength >= 2,
        weekTarget = weekTarget, weekDone = weekDone,
        // Sin la frase de los minutos: «Esta semana» ya da la cifra (Gabriel, 2026-11-26)
        warnings = week.warnings - setOfNotNull(week.minutesNote),
        info = week.info - setOfNotNull(week.minutesNote) + BADGES.filter { data.badges[it.id] == today.toString() }.map { "Medalla nueva: «${it.title}». Está en Progreso." },
        // Sin plan, las respuestas no ajustarían nada: no se pregunta
        askReadiness = askReadiness,
        // Cada caso dice lo suyo: nunca «ajustado» si nada lo ha ajustado (UX-R01-002, R3a P1)
        readinessNote = when {
            noPlan -> "Sin un plan de Brivel no hay sesión que ajustar."
            day.items.isEmpty() -> ""
            answers != null -> answersText(answers) + if (day.adjustments.isEmpty()) " La sesión queda como estaba." else ""
            planner.hasRecoverySignals -> if (day.adjustments.isEmpty()) "Con los datos de tu reloj, la sesión queda como estaba." else ""
            else -> ""  // la pregunta ya lo dice; para qué sirve, en «Por qué»
        },
        readinessAnswers = answers?.takeIf { !noPlan && day.items.isNotEmpty() },
        linked = data.cache != null, goalFinished = goalFinished,
        garminNote = GARMIN_DERIVED.takeIf { data.usesGarmin() },
        noPlan = noPlan, strengthDone = strengthDone, strengthLine = strengthLine(strengthDone, strength),
        nextRoutine = if (noPlan && day.items.isEmpty()) nextRoutine(planner, today) else null,
        outside = doneActivities(data.deviceData(today), day, data.hasPlanOn(day.date)).filter { it.outside },
        rateRun = runToRate(data, planner, today),
        why = why, figures = if (noPlan || goalFinished) emptyList() else todayFigures(week, day, weekDone, weekTarget, strengthDone, strength),
        briefs = day.items.filter { it.isStrength && it.exercises.isNotEmpty() }.associate { it.slot to exercisesBrief(it.exercises) },
    )
}

/** Cómo va el plan, en una línea: el paso de la semana o, con carrera, la fase. */
private fun planLine(step: app.brivel.engine.WeekStep?, phase: String?): String = when {
    step?.deload == true -> "Semana más suave"
    step != null && step.block == 0 && step.loadWeek == 0 -> "Primera semana: suave"
    step != null -> "Vas subiendo poco a poco"
    phase != null -> "Tu plan va por: ${Planner.PHASE_LABEL[phase]?.lowercase()}"
    else -> "Tu plan sigue su curso"
}

/** La semana en tres cifras. El domingo no sale «Mañana»: es de la semana siguiente, que aún no está calculada. */
private fun todayFigures(week: WeekView, day: DayView, cardioDone: Int, cardioPlanned: Int, strengthDone: Int, strengthPlanned: Int): List<TodayFigure> {
    val tomorrow = week.days.firstOrNull { it.date > day.date }
    return listOfNotNull(
        TodayFigure("Cardio", unitText("$cardioDone", "min"), "de $cardioPlanned", "Cardio esta semana: $cardioDone de $cardioPlanned minutos").takeIf { cardioPlanned > 0 },
        TodayFigure("Fuerza", unitText("$strengthDone", if (strengthDone == 1) "día" else "días"), "de $strengthPlanned",
            "Fuerza esta semana: $strengthDone de $strengthPlanned días").takeIf { strengthPlanned > 0 },
        tomorrow?.let { t ->
            val names = t.items.map { sportName(it.sport).lowercase() }.distinct().joinToString(" y ").ifEmpty { "descanso" }
            TodayFigure("Mañana", names.replaceFirstChar { it.uppercase() }, WEEKDAY_LABEL.getValue(t.weekday).lowercase(), "Mañana, $names")
        },
    )
}

/** «4 ejercicios: sentadilla frontal, peso muerto, zancada y posición hueca»: sin el material ni lo de los paréntesis. */
internal fun exercisesBrief(exercises: List<String>): String {
    val names = exercises.map { e ->
        e.substringBefore(":").replace(Regex("\\s*\\([^)]*\\)"), "").split(Regex(" (con|en|o|caminando) ")).first().trim().replaceFirstChar { it.lowercase() }
    }.distinct()
    val list = if (names.size == 1) names.single() else names.dropLast(1).joinToString(", ") + " y " + names.last()
    return "${exercises.size} ${if (exercises.size == 1) "ejercicio" else "ejercicios"}: $list"
}

/** El botón de las tres preguntas en Hoy (Gabriel, 2026-12-29). */
const val READINESS_ACTION = "¿Cómo has dormido? 3 preguntas"

/** Para qué sirven las tres preguntas, sin prometer un ajuste que no siempre llega (R8 sobre R3a P1). */
const val READINESS_ASK = "Sin datos de cómo has dormido. Contesta 3 preguntas y Brivel ajusta la sesión si hace falta."

/** Lo respondido hoy, sobre cuánto (R8 sobre R3a P1): «Tus respuestas, de 1 (mal) a 5 (bien): sueño 2, energía 3 y agujetas 4.» */
private fun answersText(r: Readiness) = "Tus respuestas, de 1 (mal) a 5 (bien): sueño ${r.sleep}, energía ${r.energy} y agujetas ${r.soreness}."

/**
 * Por qué toca hoy lo que toca (R3a P1, UX-R01-001), con lo mismo que decide el plan: lo que llevas esta semana de ese
 * deporte y lo que viene mañana. «Hoy toca fuerza: llevas 0 de 2 días esta semana. Mañana, rodaje suave.»
 */
private fun sportWhy(week: WeekView, day: DayView, cardioDone: Int, cardioPlanned: Int): Reason {
    val names = day.items.map { if (it.isStrength) "fuerza" else it.title.lowercase() }.distinct().joinToString(" y ")
    val main = day.items.firstOrNull { !it.isStrength }
    // Sin minutos de plan que contar (solo sesiones propias), no se dice una cuenta «de 0»
    val count = if (main != null) "llevas $cardioDone de $cardioPlanned min de cardio esta semana".takeIf { cardioPlanned > 0 }
    else week.days.count { it.date < day.date && "strength" in it.doneSports }.let { n ->
        "llevas $n de ${week.strengthDays} ${if (week.strengthDays == 1) "día" else "días"} esta semana"
    }
    // El domingo, mañana es de la semana siguiente, que aún no está calculada: no se dice
    val tomorrow = week.days.firstOrNull { it.date > day.date }?.let { t ->
        if (t.items.isEmpty()) "descanso" else t.items.map { if (it.isStrength) "fuerza" else it.title.lowercase() }.distinct().joinToString(" y ")
    }
    return Reason("Hoy toca $names" + (count?.let { ": $it" } ?: "") + "." + (tomorrow?.let { " Mañana, $it." } ?: ""), null)
}

/** El paso de la semana en un plan sin fecha, en llano (R3a P1; R8: «bloque» y «descarga» solo al tocar). */
private fun stepReason(s: app.brivel.engine.WeekStep): Reason =
    if (s.deload) Reason("Semana más suave: un 30 % menos de carga para asimilar lo entrenado.", "Práctica")
    else Reason((if (s.block == 0 && s.loadWeek == 0) "Primera semana. " else "") +
        "Cada semana que cumples, el plan sube un poco hasta tu meta, con una más suave cada pocas semanas.", "Inferencia")

/**
 * Tras «Hoy no puedo» (UX-R03A-002): «Hoy no entrenas» y adónde ha ido cada sesión, no el texto del descanso del plan.
 * Compara con la semana sin ese cambio, como el aviso (dayChangeLines); solo se calcula ese día.
 */
private fun skippedToday(data: AppData, today: LocalDate, week: WeekView): Pair<String, List<Reason>> {
    val change = data.weekChanges.getValue(week.monday)
    val asPlanned = data.copy(weekChanges = data.weekChanges + (week.monday to change.copy(changes = change.changes - Planner.weekdayOf(today))))
    val before = Planner(asPlanned, today).week(mondayOf(today))
    val lines = dayChangeLines(today.toString(), 0, today.toString(), before, week)
    return lines.first() to lines.drop(1).map { Reason("$it.", null) }
}

/** Sin plan: lo de hoy es tu rutina (o nada) y arriba, cómo estás si el reloj lo dice; vacío si no hay nada. */
private fun ownHeadline(day: DayView, planner: Planner): Pair<String, List<Reason>> {
    val form = planner.state?.let { s -> if (s.tsb >= -10) "Estás en tu punto normal." else "Llevas carga acumulada." }
    val item = day.items.firstOrNull()
    val text = when {
        item != null -> "Hoy: ${item.title}, ${item.durationMin} min"
        form != null -> form
        else -> ""  // sin reloj ni rutina hoy no hay nada que decir arriba: la tarjeta de estado no sale
    }
    return text to listOfNotNull(form?.takeIf { item != null }?.let { Reason(it, null) })
}

/** La próxima rutina de los 7 días siguientes: «Mañana, Torso» o «El viernes, Torso». */
private fun nextRoutine(planner: Planner, today: LocalDate): String? {
    for (n in 1..7) {
        val date = today.plusDays(n)
        val item = planner.day(date).items.firstOrNull { it.kind == "routine" } ?: continue
        val name = WEEKDAY_LABEL[date.weekday()]!!.lowercase()
        return (if (n == 1) "Mañana" else "El $name") + ", ${item.title}"
    }
    return null
}

private const val HEAVY_FATIGUE = "Llevas mucha fatiga acumulada."

/** La frase de arriba sale de lo mismo que decide la sesión: nunca "recuperación" arriba y "ritmo cómodo" abajo. */
private fun headline(day: DayView, planner: Planner): Pair<String, List<Reason>> {
    if (day.adjustments.isNotEmpty()) {
        val main = day.items.firstOrNull { !it.isStrength }
        return (if (main != null) "Hoy toca bajar el ritmo: ${main.title.lowercase()}" else "Hoy toca descansar") to day.adjustments
    }
    if (day.items.isEmpty()) {
        return "Hoy descansas" to (day.note?.let { listOf(Reason(it, "Práctica")) } ?: listOf(
            Reason("Recuperar también es entrenar: el cuerpo se adapta en los días sin carga.", "Práctica")))
    }
    val main = day.items.firstOrNull { !it.isStrength } ?: day.items.first()
    val form = planner.state?.let { s ->
        val tsb = s.tsb
        when {
            tsb > 5 -> "Estás descansado."
            tsb >= -10 -> "Estás en tu punto normal."
            tsb >= -30 -> "Llevas carga acumulada: es normal cuando estás construyendo."
            else -> HEAVY_FATIGUE
        }
    }
    val text = "Hoy: ${main.title.lowercase()}, ${main.durationMin} min" + if (day.items.size > 1) " y fuerza" else ""
    return text to (listOfNotNull(form?.let { Reason(it, null) }) + day.reasons)
}

// ---------------------------------------------------------------- Calendario

/**
 * Una actividad hecha, con lo que enseña su tarjeta (la misma que la de una sesión planificada hecha). `id`: abre su
 * detalle. `outside`: no cuenta por ninguna sesión del plan. `subtitle`: «Fuera del plan · a las 08:30 · Garmin X».
 */
@Serializable
data class DoneActivity(val title: String, val sport: String, val minutes: Int, val start: String?,
    val source: String? = null,  // «Garmin [modelo]» si llegó de Garmin
    val id: String? = null, val detail: String? = null, val subtitle: String? = null, val outside: Boolean = false)

@Serializable
data class CalendarDay(
    val date: String,
    val dayOfMonth: Int,
    val inMonth: Boolean,
    val isToday: Boolean,
    val planned: List<PlanItem>,
    val done: List<DoneActivity>,
    val doneSports: Set<String>,
    val manual: List<String>,  // deportes marcados a mano
)

@Serializable
data class MonthScreen(val title: String, val year: Int, val month: Int, val weeks: List<List<CalendarDay>>)

fun buildMonth(data: AppData, today: LocalDate, year: Int, month: Int, planner: Planner = Planner(data, today)): MonthScreen {
    val first = LocalDate(year, month, 1)
    var monday = mondayOf(first)
    val device = data.deviceData(today)
    val activities = device?.activities ?: emptyList()
    val byDate = activities.groupBy { it.date() }  // una vez, no una pasada por las actividades del año por cada día
    val weeks = mutableListOf<List<CalendarDay>>()
    while (monday.month.number == month || monday < first) {
        val week = planner.week(monday)
        weeks += week.days.map { d ->
            val date = LocalDate.parse(d.date)
            CalendarDay(
                date = d.date, dayOfMonth = date.day, inMonth = date.month.number == month, isToday = d.isToday,
                // Antes de elegir el objetivo no había plan: solo se muestra lo que hiciste
                planned = if (d.date < (data.goal?.since ?: "")) emptyList() else d.items, doneSports = d.doneSports,
                done = doneActivities(device, d, data.hasPlanOn(d.date), byDate[d.date] ?: emptyList()),
                // La fuerza terminada apuntando series también lleva su marca en el mes
                manual = (data.manualDone.filter { it.date == d.date }.map { it.sport } +
                    listOfNotNull("strength".takeIf { s -> s in d.doneSports && (byDate[d.date] ?: emptyList()).none { HEALTH_ACTIVITY_SPORTS[it["type"].str()] == s } })).distinct(),
            )
        }
        monday = monday.plusDays(7)
    }
    return MonthScreen("${MONTH_LABEL[month - 1].replaceFirstChar { it.uppercase() }} $year", year, month, weeks)
}

internal fun doneTitle(a: JsonObject, device: IntervalsCache): String = activityTitle(a) ?: a["name"].str() ?: titleFromHr(a, device.athlete)

/** Ese día hay un plan de Brivel (con un objetivo propio, «Ya tengo mi rutina», no lo hay). */
internal fun AppData.hasPlanOn(date: String): Boolean = goal != null && goal.kind != GoalKind.OWN && date >= goal.since

/** Las actividades hechas ese día. `hasPlan`: ese día había plan, así que lo que no cuenta por él es «fuera del plan». */
internal fun doneActivities(device: IntervalsCache?, day: DayView, hasPlan: Boolean,
                            ofDay: List<JsonObject>? = device?.activities?.filter { it.date() == day.date }): List<DoneActivity> {
    device ?: return emptyList()
    val counted = day.items.mapNotNull { it.doneId }.toSet()
    return (ofDay ?: emptyList()).filter { HEALTH_ACTIVITY_SPORTS[it["type"].str()] != null }.map { a ->
        val id = a["id"].str()
        val start = a["start_date_local"].str()?.drop(11)?.take(5)
        val outside = id == null || id !in counted
        DoneActivity(title = doneTitle(a, device),
            sport = HEALTH_ACTIVITY_SPORTS[a["type"].str()]!!,
            minutes = ((a["moving_time"].num() ?: 0.0) / 60).toInt(),
            start = start, source = a["brivel_source"].str(), id = id, outside = outside,
            detail = activityDetail(HEALTH_ACTIVITY_SPORTS[a["type"].str()]!!, a["distance"].num(), a["moving_time"].num(),
                a["average_heartrate"].num(), null),
            subtitle = doneSubtitle(outside && hasPlan, start, a["brivel_source"].str()))
    }
}

/**
 * Título sin zonas (Salud, Garmin sin desglose), con la FC media frente a tu umbral. La media de unas series engaña, así
 * que dice cuánto costó y no qué sesión fue. Sin FC o sin umbral, solo el deporte. Cortes del 85 % y 95 %: [Inferencia].
 */
private fun titleFromHr(a: JsonObject, athlete: JsonObject): String {
    val label = SPORT_LABEL[HEALTH_ACTIVITY_SPORTS[a["type"].str()]] ?: "Entrenamiento"
    val lthr = (athlete["sportSettings"] as? JsonArray)?.map { it.jsonObject }
        ?.firstOrNull { s -> (s["types"] as? JsonArray)?.any { it.jsonPrimitive.content == a["type"].str() } == true }?.get("lthr").num()
    val avg = a["average_heartrate"].num()
    if (lthr == null || lthr <= 0 || avg == null) return label
    val easy = avg < 0.85 * lthr
    return "$label · " + when {
        easy && (a["moving_time"].num() ?: 0.0) >= 90 * 60 -> "Tirada larga"
        easy -> "Rodaje suave"
        avg < 0.95 * lthr -> "Ritmo medio"
        else -> "Ritmo alto"
    }
}

// ---------------------------------------------------------------- Progreso

@Serializable
data class Point(val date: String, val value: Double)

@Serializable
data class Metric(
    val key: String,
    val label: String,
    val unit: String,
    val explanation: String,
    val points: List<Point>,
    val latest: Double?,
    val normalLow: Double?,  // tu rango: media ± 1 DT de los últimos 60 días con dato, con el ancho mínimo de withRange
    val normalHigh: Double?,
    val higherIsBetter: Boolean?,
    val source: String? = null,  // «Garmin» o «Garmin y Apple Salud» si sus datos salen de ahí (atribución obligatoria)
    val trend: List<Point> = emptyList(),  // «Tu tendencia»: la media de los 7 días que acaban en cada día (trendOf)
    val change: String? = null,  // la tendencia de hoy frente a la de hace 4 semanas, en una frase (trendChange)
    val changeGood: Boolean? = null,  // si ese cambio es bueno; null: ni bueno ni malo, o igual
    // «Tu rango», del núcleo y solo de aquí (decisión 8 del director, Charts.kt): lo que se juzga es la tendencia
    val judged: Double? = null,  // la cifra grande: la tendencia de 7 días, o el último dato si no hay tendencia
    val valueText: String = metricValueText(key, unit, latest),  // esa cifra con su unidad, de Formats.kt: «6 h 51 min», «58 ms»
    val valueNote: String? = null,  // «Media de 7 días hasta el 28 nov · último dato, 48 ms»
    val rangeState: RangeState = RangeState.NONE,
    val rangeText: String? = null,  // «Dentro de tu rango (48–62)»
    val rangeTone: Tone = Tone.OK,  // CAUTION solo si se sale hacia el lado malo de una métrica con lado malo
)

/** Periodos de las gráficas de salud: 7, 30 y 90 días; empieza en 30 (decidido el 2026-12-01). */
val CHART_DAYS: List<Int> = listOf(7, 30, 90)
const val CHART_DEFAULT_DAYS = 30

/** Los puntos de los últimos `days` días hasta el último con dato (las gráficas de 7, 30 y 90 días). */
fun lastDays(points: List<Point>, days: Int): List<Point> {
    val last = points.lastOrNull() ?: return emptyList()
    val from = LocalDate.parse(last.date).plusDays(-(days - 1)).toString()
    return points.filter { it.date >= from }
}

/** La fecha corta del pie de una gráfica: «6 oct». */
fun chartDate(date: String): String = shortDate(date)

/**
 * «Tu tendencia» (2026-12-01): en cada día con dato, la media de los días con dato de esa semana (ese día y los 6
 * anteriores), con al menos 4; así una mala noche no hunde la línea. [Práctica: media móvil de 7 días]
 */
fun trendOf(points: List<Point>): List<Point> = points.mapNotNull { p ->
    val from = LocalDate.parse(p.date).plusDays(-6).toString()
    val week = points.filter { it.date in from..p.date }
    week.takeIf { it.size >= 4 }?.let { Point(p.date, it.sumOf { w -> w.value } / it.size) }
}

/**
 * La tendencia de hoy frente a la de hace 4 semanas (la última con fecha de entonces o antes), en una frase y si es buena.
 * Menos de un 2 % de cambio cuenta como igual. null: no hay tendencia de hace 4 semanas.
 */
fun trendChange(key: String, unit: String, trend: List<Point>, better: Boolean?): Pair<String, Boolean?>? {
    val now = trend.lastOrNull() ?: return null
    val ago = LocalDate.parse(now.date).plusDays(-28).toString()
    val then = trend.lastOrNull { it.date <= ago } ?: return null
    val d = now.value - then.value
    if (abs(d) < 0.02 * abs(then.value)) return "Igual que hace 4 semanas" to null
    val more = if (d > 0) "más" else "menos"
    val text = when {
        key == "sleep" -> "Duermes ${pyRound(abs(d) * 60)} min $more que hace 4 semanas"
        key == "steps" -> "${integerText(pyRound(abs(d)).toLong())} pasos $more al día que hace 4 semanas"
        else -> "${num(abs(d), if (abs(d) >= 10) 0 else 1)}${if (unit.startsWith("/") || unit == "%") unit else " $unit"} $more que hace 4 semanas"
    }
    return text.replace("  ", " ") to better?.let { it == (d > 0) }
}

/** El tono de cada estado de entrenamiento: el color sale de aquí y no de comparar la etiqueta (R8 P5). */
val TrainingState.tone: Tone get() = when (this) {
    TrainingState.NONE -> Tone.REST
    TrainingState.OVERLOAD, TrainingState.DETRAINING -> Tone.CAUTION
    else -> Tone.OK
}

/** Estado de entrenamiento: su clave, una palabra, qué significa y su color. */
@Serializable
data class StatusView(val state: TrainingState, val label: String, val text: String, val tone: Tone)

/** Una cifra llana de «Carga y frescura»: «Carga acumulada · 37 · 6 semanas» (R7 P4). */
@Serializable
data class LoadRow(val label: String, val value: String, val detail: String)

/** Tiempo previsto en una distancia, y de dónde sale. */
@Serializable
data class Prediction(val distance: String, val time: String)

@Serializable
data class RecentActivity(
    val date: String,
    val title: String,
    val sport: String,
    val minutes: Int,
    val load: Int?,
    val detail: String? = null,  // "10,2 km · 5:12 /km · 148 ppm · carga 62"
    val zoneMinutes: List<Int> = emptyList(),  // minutos en Z1–Z7 (de intervals.icu o del móvil)
    val zones: List<ZoneRow> = emptyList(),  // los mismos minutos como filas con su nombre llano (R7 P7)
    val source: String? = null,  // «Garmin [modelo]» si llegó de Garmin
    val own: String? = null,  // id de la actividad (propia o del reloj): abre su detalle (Activities.kt)
)

/** Una línea con lo medido: distancia, ritmo (a pie, /km) o velocidad (bici, km/h), pulso medio y carga. */
internal fun activityDetail(sport: String, meters: Double?, seconds: Double?, avgHr: Double?, load: Double?): String? {
    val parts = mutableListOf<String>()
    if (meters != null && meters > 0) {
        parts += unitText(fmt(meters / 1000, 1).replace('.', ','), "km")
        if (seconds != null && seconds > 0) {
            parts += if (sport == "cycling") unitText(fmt(meters / seconds * 3.6, 1).replace('.', ','), "km/h")
            else if (sport == "swimming_pool" || sport == "swimming_open") unitText(raceTime(seconds / 60 / (meters / 100)), "/100${NBSP}m")
            else unitText(raceTime(seconds / 60 / (meters / 1000)), "/km")
        }
    }
    avgHr?.let { parts += unitText("${pyRound(it)}", "ppm") }
    load?.let { parts += "carga ${pyRound(it)}" }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Serializable
data class ProgressScreen(
    val linked: Boolean,
    val metrics: List<Metric>,
    val weeklyMinutes: List<Point>,
    val status: StatusView? = null,
    val predictions: List<Prediction> = emptyList(),
    val predictionSource: String? = null,  // "tu capacidad aeróbica (52)" o "tu mejor carrera de entrenamiento"
    val recent: List<RecentActivity> = emptyList(),
    val garminNote: String? = null,  // forma, estado y tiempos previstos calculados en parte con datos de Garmin
    val milestones: List<Milestone> = emptyList(),  // mejores marcas y semanas seguidas cumpliendo la OMS (Milestones.kt)
    val strengthRecords: List<Milestone> = emptyList(),  // el mayor peso de cada ejercicio; no necesita reloj
    val thresholds: List<Threshold> = emptyList(),  // de intervals.icu
    val measures: List<Metric> = emptyList(),  // medidas corporales apuntadas a mano (Training.kt); no necesitan reloj
    val curves: List<Curve> = emptyList(),  // curvas de potencia y de ritmo de las actividades propias (Activities.kt)
    val badges: BadgesScreen? = null,  // medallas, puntos y nivel (Badges.kt)
    val weeklyTarget: Int = FLOOR_AEROBIC,  // la meta de «Minutos por semana» (weeklyTarget) y su explicación
    val weeklyTargetNote: String = weeklyTargetNote(FLOOR_AEROBIC),
    val weeklyChart: WeeklyChart? = null,  // las barras de la semana con fechas, estados y su frase (R7 P5)
    val load: List<LoadRow> = emptyList(),  // carga acumulada, fatiga y frescura en llano, sin la línea de arriba (R7 P4)
    val loadNote: String = FRESHNESS_NOTE,
)

/**
 * Los minutos a la semana que la OMS recomienda a esta persona: 150, y con menos de 18 años 60 al día de media (420),
 * la misma edad y el mismo suelo que usa el motor (aerobicFloor). Antes las pantallas decían «de 150» a todos (2026-11-26).
 */
fun weeklyTarget(data: AppData, today: LocalDate): Int =
    if (data.profile?.birthYear?.let { today.year - it < 18 } == true) YOUTH_AEROBIC else FLOOR_AEROBIC

fun weeklyTargetNote(target: Int): String =
    if (target == YOUTH_AEROBIC) "A tu edad, la OMS recomienda 60 minutos al día de media: unos 420 a la semana."
    else "La OMS recomienda al menos 150 minutos moderados (o 75 intensos) a la semana."

/** h:mm:ss o mm:ss. */
fun raceTime(minutes: Double): String {
    val total = pyRound(minutes * 60)
    val (h, m, s) = Triple(total / 3600, total % 3600 / 60, total % 60)
    fun two(n: Int) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}

/** Los minutos moderados equivalentes (OMS) de cada una de las últimas `weeks` semanas, de la más antigua a la actual. */
internal fun weeklyMinutes(activities: List<JsonObject>, today: LocalDate, weeks: Int): List<Point> = (0 until weeks).reversed().map { w ->
    val monday = mondayOf(today).plusDays(-7 * w)
    val start = monday.toString()
    val end = monday.plusDays(7).toString()
    val minutes = activities.filter { it.date() >= start && it.date() < end }.sumOf { a ->
        val z = a["icu_hr_zone_times"].nums()
        if (z.size < 7) (a["moving_time"].num() ?: 0.0) / 60 else (z[1] + z[2] + 2 * (z[3] + z[4] + z[5] + z[6])) / 60
    }
    Point(start, minutes)
}

fun buildProgress(data: AppData, today: LocalDate, days: Int = 90): ProgressScreen {
    val records = strengthRecords(data.sets)
    val measures = measureMetrics(data.measurements)
    val badges = badgesScreen(data, today)
    val target = weeklyTarget(data, today)
    val cache = data.deviceData(today)
        ?: return ProgressScreen(false, emptyList(), emptyList(), strengthRecords = records, measures = measures, badges = badges,
            weeklyTarget = target, weeklyTargetNote = weeklyTargetNote(target))
    val since = today.plusDays(-days).toString()
    val wellness = cache.wellness.filter { (it["id"].str() ?: "") >= since }.sortedBy { it["id"].str() }
    fun series(key: String, label: String, unit: String, explanation: String, better: Boolean?,
               value: (kotlinx.serialization.json.JsonObject) -> Double?): Metric? {
        val points = wellness.mapNotNull { w -> value(w)?.takeIf { it != 0.0 }?.let { Point(w["id"].str()!!, it) } }
        if (points.isEmpty()) return null
        val recent = points.takeLast(60).map { it.value }
        val mean = recent.average()
        val sd = if (recent.size > 1) sqrt(recent.sumOf { (it - mean) * (it - mean) } / (recent.size - 1)) else 0.0
        // La carga y la frescura ya son medias: sin tendencia encima y sin «Tu rango», que no dice nada (UX-R07-019)
        val own = key != "ctl" && key != "tsb"
        val trend = if (own) trendOf(points) else emptyList()
        val change = trendChange(key, unit, trend, better)
        return Metric(key, label, unit, explanation, points, points.last().value,
            if (own && recent.size >= 7) mean - sd else null, if (own && recent.size >= 7) mean + sd else null, better,
            data.sourceOf(key, since), trend, change?.first, change?.second).withRange()
    }
    val metrics = listOfNotNull(
        series("sleep", "Sueño", "h", "Horas dormidas cada noche, según tu reloj.", true) { w -> w["sleepSecs"].num()?.let { it / 3600 } },
        series("sleepScore", "Calidad del sueño", "/100", "Puntuación del sueño de tu reloj.", true) { it["sleepScore"].num() },
        series("deepSleep", "Sueño profundo", "min", "Minutos de sueño profundo cada noche, según tu reloj.", true) { it["brivel_deep"].num() },
        series("remSleep", "Sueño REM", "min", "Minutos de sueño REM cada noche, según tu reloj.", true) { it["brivel_rem"].num() },
        series("hrv", "Variabilidad del pulso", "ms", GLOSSARY["Variabilidad del pulso"]!!, true) { it["hrv"].num() },
        series("restingHR", "Pulso en reposo", "ppm", GLOSSARY["Pulso en reposo"]!!, false) { it["restingHR"].num() },
        series("vo2max", "Capacidad aeróbica", "", GLOSSARY["Capacidad aeróbica"]!!, true) { it["vo2max"].num() },
        series("spo2", "Oxígeno en sangre", "%", "Saturación de oxígeno que estima tu reloj, normalmente mientras duermes. No es una medición médica.", null) { it["spO2"].num() },
        series("respiration", "Respiración", "rpm", "Respiraciones por minuto, según tu reloj.", null) { it["respiration"].num() },
        series("stress", "Estrés", "/100", "La puntuación de estrés de tu reloj, media del día.", false) { it["brivel_stress"].num() },
        series("weight", "Peso", "kg", "Tu peso, de la báscula o del reloj.", null) { it["weight"].num() },
        series("bodyFat", "Grasa corporal", "%", "Porcentaje de grasa que estima tu báscula.", null) { it["bodyFat"].num() },
        // Hoy no ha terminado: sus pasos van por debajo de cualquier día completo. El nombre dice que son los de ayer,
        // para que nadie los compare con los de hoy de Health Connect o Apple Salud
        series("steps", "Pasos", "", "Pasos al día.", true) { w -> w["steps"].num().takeIf { w["id"].str() != today.toString() } }
            ?.let { m -> if (m.points.last().date == today.plusDays(-1).toString()) m.copy(label = "Pasos de ayer") else m },
        series("ctl", "Carga acumulada", "", GLOSSARY["Carga acumulada"]!!, true) { it["ctl"].num() },
        series("tsb", "Frescura", "", GLOSSARY["Frescura"]!!, null) { w ->
            val ctl = w["ctl"].num(); val atl = w["atl"].num()
            if (ctl != null && atl != null) ctl - atl else null
        },
    )
    // Minutos moderados equivalentes por semana (OMS): Z1 no cuenta, Z2–Z3 ×1, Z4 o más ×2 (zonas de intervals.icu); sin
    // zonas (entrenamientos del móvil sin pulso), el tiempo entero cuenta como moderado [Inferencia]
    val weekly = weeklyMinutes(cache.activities, today, days / 7)

    // Estado de entrenamiento: carga de esta semana frente a la habitual y forma de hoy frente a la de hace 4 semanas
    val withLoad = cache.wellness.filter { it["ctl"].num() != null }.sortedBy { it["id"].str() }
    val status = withLoad.lastOrNull()?.let { last ->
        val ago = today.plusDays(-28).toString()
        val ctl28 = withLoad.lastOrNull { (it["id"].str() ?: "") <= ago }?.get("ctl").num()
        val vo2 = wellness.mapNotNull { w -> w["vo2max"].num()?.takeIf { it > 0 }?.let { w["id"].str()!! to it } }
        val vo2Trend = vo2.lastOrNull()?.let { (_, now) -> vo2.lastOrNull { it.first <= ago }?.second?.let { now - it } }
        val (state, text) = trainingStatus(last["ctl"].num()!!, ctl28, last["atl"].num() ?: 0.0, vo2Trend)
        StatusView(state, state.label, text, state.tone)
    }
    // Las tres cifras de la carga en llano, sin la línea que exageraba 1,5 puntos (UX-R07-005). La fatiga ya estaba en
    // el glosario y no se enseñaba (UX-R07-019)
    val load = withLoad.lastOrNull()?.let { last ->
        val ctl = last["ctl"].num() ?: 0.0
        val atl = last["atl"].num() ?: 0.0
        val tsb = ctl - atl
        // Las mismas cifras que las filas de debajo: dos redondeos distintos de lo mismo es lo que señaló UX-R07-012
        listOf(
            LoadRow("Carga acumulada", metricNumber("ctl", ctl), "últimas 6 semanas"),
            LoadRow("Fatiga", metricNumber("atl", atl), "última semana"),
            LoadRow("Frescura", (if (tsb > 0) "+" else "") + metricNumber("tsb", tsb), freshnessText(tsb)),
        )
    } ?: emptyList()

    // Tiempos previstos (Daniels y Gilbert 1979): con el VO2max del reloj de los últimos 30 días; si no, con el VDOT de tu
    // mejor carrera de 3 km o más en 90 días (un entrenamiento no es a tope: la previsión queda por lo alto)
    val monthAgo = today.plusDays(-30).toString()
    val recentVo2 = wellness.lastOrNull { (it["id"].str() ?: "") >= monthAgo && (it["vo2max"].num() ?: 0.0) > 0 }
        ?.get("vo2max").num()
    val bestRun = cache.activities.filter { it["type"].str() == "Run" && (it["distance"].num() ?: 0.0) >= 3000 &&
        (it["moving_time"].num() ?: 0.0) >= 12 * 60 && it.date() >= since }
        .maxOfOrNull { vdot(it["distance"].num()!!, it["moving_time"].num()!! / 60) }?.takeIf { it in 20.0..85.0 }
    val (vo2, source) = when {
        recentVo2 != null -> recentVo2 to "tu capacidad aeróbica (${fmt(recentVo2, 0)}), estimada por tu reloj"
        bestRun != null -> bestRun to "tu mejor carrera de entrenamiento de los últimos 90 días; con una carrera a tope sale más preciso"
        else -> null to null
    }
    val predictions = vo2?.let { v -> RACE_DISTANCES.map { (name, m) -> Prediction(name, raceTime(danielsTime(v, m))) } } ?: emptyList()

    val recent = cache.activities.filter { !it["start_date_local"].str().isNullOrEmpty() }
        .sortedByDescending { it["start_date_local"].str() }.take(10).map { a ->
            val sport = HEALTH_ACTIVITY_SPORTS[a["type"].str()] ?: "other"
            RecentActivity(a.date(), a["name"].str()?.takeIf { it.isNotBlank() } ?: activityTitle(a) ?: titleFromHr(a, cache.athlete),
                sport, pyRound((a["moving_time"].num() ?: 0.0) / 60), a["icu_training_load"].num()?.let { pyRound(it) },
                activityDetail(sport, a["distance"].num(), a["moving_time"].num(), a["average_heartrate"].num(), a["icu_training_load"].num()),
                a["icu_hr_zone_times"].nums().takeIf { it.sum() > 0 }?.map { pyRound(it / 60) } ?: emptyList(),
                source = a["brivel_source"].str(), own = a["id"].str())
        }.map { it.copy(zones = zoneRows(it.zoneMinutes)) }
    return ProgressScreen(true, metrics, weekly, status, predictions, source, recent, GARMIN_DERIVED.takeIf { data.usesGarmin() },
        milestones = listOfNotNull(whoStreak(weekly, target)) + longest(cache.activities), strengthRecords = records,
        thresholds = data.cache?.let { thresholds(it.athlete) } ?: emptyList(), measures = measures,
        curves = curves(data.activities, since), badges = badges, weeklyTarget = target, weeklyTargetNote = weeklyTargetNote(target),
        weeklyChart = weeklyChart(weekly, target, today), load = load)
}

/** De dónde salen los puntos de una métrica: Garmin, sola o con el móvil; null si Garmin no aporta ninguno. */
private fun AppData.sourceOf(key: String, since: String): String? {
    if (!usesGarmin()) return null
    val pick: (DailyHealth) -> Double? = when (key) {
        "sleep" -> { d -> d.sleepMinutes }
        "hrv" -> { d -> d.hrv }
        "restingHR" -> { d -> d.restingHr }
        "vo2max" -> { d -> d.vo2max }
        "weight" -> { d -> d.weightKg }
        "steps" -> { d -> d.steps }
        "deepSleep" -> { d -> d.deepSleepMinutes }
        "remSleep" -> { d -> d.remSleepMinutes }
        "spo2" -> { d -> d.spo2 }
        "respiration" -> { d -> d.respiratoryRate }
        "stress" -> { d -> d.stress }
        "bodyFat" -> { d -> d.bodyFat }
        // La forma y la forma física salen de las actividades: Garmin contribuye si alguna es suya
        else -> return if (garmin!!.workouts.any { it.start >= since }) "En parte con datos de Garmin" else null
    }
    val fromGarmin = garmin!!.days.filter { it.date >= since && pick(it) != null }.map { it.date }.toSet()
    if (fromGarmin.isEmpty()) return null
    val fromPhone = health?.days?.any { it.date >= since && it.date !in fromGarmin && pick(it) != null } == true
    return if (fromPhone) "Garmin y ${health!!.source}" else "Garmin"
}

/** «Fuerza: 1 de 3 días (mínimo 2)»: cuenta lo hecho, no lo planificado (antes decía «mínimo cumplido» un lunes sin nada). */
internal fun strengthLine(done: Int, planned: Int): String =
    if (done >= 2) "Fuerza: $done días hechos, mínimo cumplido"
    else "Fuerza: $done de $planned ${if (planned == 1) "día" else "días"} (mínimo 2)"

/** Minutos equivalentes (como los cuenta el plan) de las sesiones de cardio de la semana; con onlyDone, solo las hechas. */
internal fun cardioMinutes(days: List<DayView>, onlyDone: Boolean): Int = pyRound(days.sumOf { d ->
    d.items.filter { !it.isStrength && (!onlyDone || it.slot in d.doneSports || it.sport in d.doneSports) }
        .mapNotNull { it.session }.sumOf { equivalentMinutes(it) }
}.toDouble())
