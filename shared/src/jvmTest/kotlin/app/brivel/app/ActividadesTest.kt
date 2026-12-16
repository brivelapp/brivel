package app.brivel.app

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tanda «Actividades» (2026-12-16): el recorrido coloreado y con kilómetros, y lo hecho fuera del plan igual que lo planificado. */
class ActividadesTest {
    private val today = LocalDate(2026, 11, 14)

    @Test
    fun `el subtitulo de lo hecho cambia solo en una palabra`() {
        assertEquals("Fuera del plan · a las 08:30 · Garmin Forerunner", doneSubtitle(true, "08:30", "Garmin Forerunner"))
        assertEquals("a las 08:30 · Garmin Forerunner", doneSubtitle(false, "08:30", "Garmin Forerunner"))
        assertEquals("Fuera del plan", doneSubtitle(true, null, null))
        assertNull(doneSubtitle(false, null, null))
    }

    @Test
    fun `lo hecho fuera del plan lleva los mismos datos que lo planificado y se abre igual`() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today }).also {
            it.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", cardio = listOf("running"),
                days = mapOf("MON" to 60, "TUE" to 45, "WED" to 60, "THU" to 45, "FRI" to 60, "SAT" to 90, "SUN" to 60)))
            it.setGoal(GoalKind.FITNESS, null)
        }
        val saturday = "2026-11-14"
        val morning = OwnActivity(OWN_ID + "${saturday}T08:00:00", "running", "${saturday}T08:00:00", 5400.0, meters = 15000.0, avgHr = 150.0)
        val evening = OwnActivity(OWN_ID + "${saturday}T18:00:00", "cycling", "${saturday}T18:00:00", 2400.0, meters = 15000.0, avgHr = 130.0)
        val data = app.data.copy(activities = listOf(morning, evening))
        val planner = Planner(data, today)
        val day = planner.day(LocalDate.parse(saturday))
        val done = doneActivities(data.deviceData(today), day, true)
        assertEquals(2, done.size)
        val counted = day.items.mapNotNull { it.doneId }
        assertEquals(1, counted.size, "una sola actividad cuenta por la sesión: $counted")
        val (inside, outside) = done.partition { !it.outside }
        assertEquals(counted, inside.map { it.id })
        // La misma información en las dos: título, deporte, minutos, datos y subtítulo con hora
        for (d in done) {
            assertNotNull(d.id); assertNotNull(d.detail); assertTrue(d.minutes > 0); assertTrue(d.title.isNotBlank())
            assertTrue(d.subtitle!!.contains("a las "), d.subtitle)
        }
        assertTrue(outside.single().subtitle!!.startsWith("Fuera del plan · a las "), outside.single().subtitle)
        assertFalse(inside.single().subtitle!!.contains("Fuera"))
        assertEquals(inside.single().subtitle, day.items.single { it.doneId != null }.doneNote)
        // Sin plan ese día, nada es «fuera del plan»
        assertFalse(doneActivities(data.deviceData(today), day, false).any { it.subtitle!!.contains("Fuera") })
        // Y las dos se abren: la propia con su detalle, que sí tiene su resumen
        assertEquals("Carrera", app.run { activityScreen(morning, null, null).title })
    }

    @Test
    fun `una actividad del reloj tambien tiene detalle, con su resumen y sin series`() {
        val a = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"id":"garmin-1","type":"Run","start_date_local":"2026-11-14T08:00:00","moving_time":1800,"distance":5000,"average_heartrate":150,"max_heartrate":171,"total_elevation_gain":42,"icu_average_watts":0}""",
        ) as kotlinx.serialization.json.JsonObject
        val s = deviceActivityScreen(a, "Carrera", "Garmin Forerunner")!!
        assertEquals("Garmin Forerunner", s.source)
        assertEquals(listOf("Tiempo", "Distancia", "Ritmo medio", "Pulso medio", "Pulso máximo", "Desnivel"), s.stats.map { it.label })
        assertTrue(s.charts.isEmpty() && s.track.isEmpty() && s.laps.isEmpty())
        assertEquals(DEVICE_ACTIVITY_NOTE, s.note)
        assertFalse(s.deletable)
    }

    @Test
    fun `toda actividad hecha que se enseña se abre, también la del reloj`() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today }).also {
            it.saveProfile(UserProfile(birthYear = 1990, cardio = listOf("running")))
            it.setGoal(GoalKind.FITNESS, null)
            it.importHealth(HealthSnapshot("Health Connect", emptyList(),
                listOf(Workout("hc-9", "running", "2026-11-14T07:30:00", 45.0, avgHr = 150.0, maxHr = 171.0, distanceMeters = 8000.0)), "2026-11-14"))
        }
        val shown = app.month(2026, 11).weeks.flatten().flatMap { it.done }
        assertTrue(shown.isNotEmpty() && shown.all { it.id != null }, shown.toString())
        for (d in shown) {
            val screen = assertNotNull(app.activity(d.id!!), "sin pantalla para ${d.id}")
            assertEquals(d.title, screen.title)
            assertTrue(screen.stats.any { it.label == "Pulso máximo" && it.value == "171 ppm" })
        }
        assertEquals(shown.map { it.id }, app.progress().recent.map { it.own })  // Progreso abre las mismas
    }
}
