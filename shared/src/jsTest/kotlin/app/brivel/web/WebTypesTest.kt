package app.brivel.web

import app.brivel.app.NextSet
import app.brivel.app.RestState
import app.brivel.app.OwnSession
import app.brivel.app.OwnStep
import app.brivel.app.GoalKind
import app.brivel.app.chartView
import app.brivel.app.library
import app.brivel.app.Routine
import app.brivel.app.RoutineExercise
import app.brivel.app.KeyValueStore
import app.brivel.app.BrivelApp
import app.brivel.app.UserProfile
import app.brivel.app.DailyHealth
import app.brivel.app.HealthSnapshot
import app.brivel.app.Workout
import app.brivel.app.OwnActivity
import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

private val fs: dynamic = js("process.getBuiltinModule('fs')")

/** web/src/types.ts está escrito a mano: cada campo que declara tiene que salir en el JSON de Hoy, la sesión de fuerza, una figura, el mes o el progreso. */
class WebTypesTest {
    private class MemoryStore : KeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun read(key: String) = map[key]
        override fun write(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }

    /** Quien empieza, con una carrera de ayer sin valorar: Hoy le pregunta cómo fue (rateRun). */
    private fun beginnerToday() = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 10, 30) }).run {
        saveProfile(UserProfile(birthYear = 1990, level = "beginner", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 45, "SAT" to 45)))
        setGoal(GoalKind.FITNESS)
        replaceData(data.copy(activities = listOf(OwnActivity("r1", "running", "2026-10-29T08:00:00", 1800.0, 3750.0, source = "gps"))))
        todayScreen().also { check(it.rateRun != null) }
    }

    private fun keys(e: JsonElement): Set<String> = when (e) {
        is JsonObject -> e.keys + e.values.flatMap { keys(it) }
        is JsonArray -> e.flatMap { keys(it) }.toSet()
        else -> emptySet()
    }

    @Test
    fun typesMatchTodayJson() {
        // Viernes de descanso (con su motivo) y sábado con bici por pasos y fuerza: entre los dos salen todos los tipos
        var today = LocalDate(2026, 10, 30)
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
            cardio = listOf("running", "cycling"), days = mapOf("MON" to 60, "TUE" to 60, "THU" to 75, "SAT" to 90, "SUN" to 60)))
        app.setGoal(GoalKind.FITNESS)
        val json = Json { encodeDefaults = true }
        val sent = listOf(30, 31).flatMap { d ->
            today = LocalDate(2026, 10, d)
            val screen = app.todayScreen()
            // La sesión de fuerza con una serie de la semana anterior y otra de hoy, y una figura
            val strength = app.strengthScreen(today.toString())?.let { s ->
                val e = s.exercises.first()
                app.logSet(today.plusDays(-7).toString(), e.name, 1, 40.0, e.repsHigh, 2)
                app.logSet(today.toString(), e.name, 1, 42.0, e.repsLow, null)
                json.encodeToString(app.strengthScreen(today.toString()))
            }
            (listOfNotNull(json.encodeToString(screen), strength, json.encodeToString(app.exerciseFigure("Sentadilla con barra")!!))).flatMap { keys(Json.parseToJsonElement(it)) }
        }.toSet() + keys(Json.parseToJsonElement(json.encodeToString(beginnerToday())))
        // Calendario y Progreso, con datos de Salud (días, entrenamientos con pulso, zonas y distancia)
        app.importHealth(HealthSnapshot("Apple Salud",
            (1..40).map { n -> DailyHealth(today.plusDays(-n).toString(), 420.0 + n % 7, 50.0 + n % 9, 50.0 + n % 4, 72.0, 8000.0 + 100 * n) },
            (1..20).map { n -> Workout("w$n", if (n % 2 == 0) "running" else "cycling", "${today.plusDays(-2 * n)}T08:00:00", 50.0,
                145.0, 170.0, listOf(300.0, 1200.0, 900.0, 300.0, 200.0, 100.0, 0.0), 9000.0) }, today.toString()))
        app.saveRoutine(Routine("", "Torso", listOf(RoutineExercise("Flexiones", 3, 8, 12)), listOf("MON"), since = ""))
        // Entrenar: una medida, el historial de un ejercicio con peso, la serie que toca y el entreno libre de hoy
        app.logMeasure("waist", 82.0)
        app.logSet(today.toString(), "Flexiones", 1, 20.0, 8, null)
        // Una actividad propia (grabada: 1,6 km con recorrido y vueltas), el material que se la apunta y las medallas
        app.utcOffsetSeconds = { 0 }
        app.saveGear(null, "Zapatillas", "running", today.plusDays(-30).toString(), 100.0, 50.0)
        val t0 = 1_793_260_800L  // 2026-10-29T08:00:00Z
        app.startRecording("running", t0)
        for (t in 0..400) app.recordPoint(t0 + t, 38.5 + (t * 4 + 80 * kotlin.math.sin(t / 30.0)) / 111195.0, -0.1 + t * 0.00001, 50.0 + t % 30, 8.0)  // el ritmo cambia: así sale el color por tramos
        app.pauseRecording(t0 + 400)
        val own = app.finishRecording()
        // Hoy a gusto: un widget con dato (sueño de Salud) y otro sin él (peso sin apuntar)
        app.addWidget("sleep", false)
        app.addWidget("weight", true)
        // «Tu cuerpo hoy» con lo respondido y la hoja «Mover» del sábado (UX T3)
        app.answerReadiness(3, 3, 3)
        val slot = app.day(today.toString()).items.first().slot
        val screens = listOf(json.encodeToString(app.todayScreen()), json.encodeToString(app.moveSheet(today.toString(), slot)),json.encodeToString(app.month(2026, 10)), json.encodeToString(app.calendarWeek(today.toString())), json.encodeToString(app.progress()),
            json.encodeToString(library()), json.encodeToString(app.routines),  // la biblioteca y las rutinas, en Entrenar
            json.encodeToString(app.exerciseHistory("Flexiones")), json.encodeToString(app.startWorkout(null)),
            json.encodeToString(NextSet(0, 1)), json.encodeToString(RestState(today.toString(), "Flexiones", 1, 0, 90)),
            json.encodeToString(app.myExercises()),
            json.encodeToString(app.strengthButtons(today.toString())), json.encodeToString(app.strengthDoneRows(today.toString())),
            json.encodeToString(app.planOverview()), json.encodeToString(app.activities()), json.encodeToString(app.activity(own)),
            json.encodeToString(chartView(app.progress().metrics.first(), 30)),  // la ventana de una gráfica (Charts.kt)
            json.encodeToString(app.gear()), json.encodeToString(app.todayWidgets()), json.encodeToString(app.widgetChoices()), json.encodeToString(app.progressTiles()), json.encodeToString(app.tileChoices()),
            json.encodeToString(app.saveOwnSession(OwnSession("", "Series", "running", listOf(OwnStep("Rápido", 3.0, "Z4", 5, 2.0)), listOf("TUE"), since = ""))))
        val all = sent + screens.flatMap { keys(Json.parseToJsonElement(it)) }
        val types = fs.readFileSync(js("process.env.WEB_TYPES"), "utf8") as String
        val declared = Regex("""(\w+)\??:\s""").findAll(types.substringAfter("export type Tone")).map { it.groupValues[1] }.toSet()
        assertEquals(emptySet(), declared - all, "campos de web/src/types.ts que el núcleo ya no manda")
    }
}
