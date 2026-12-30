package app.brivel.app

import app.brivel.engine.plusDays
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** La semana debajo del mes (Calendario, opción C; Gabriel, 2026-12-30). */
class CalendarWeekTest {
    private class Memory(private val m: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        override fun read(key: String) = m[key]
        override fun write(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
    }
    private val monday = LocalDate(2026, 11, 16)
    private fun app(today: LocalDate = monday) = BrivelApp(Memory(), Memory(), { today }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        setGoal(GoalKind.FITNESS)
    }

    @Test fun `los siete días con lo mismo que el mes, y mover solo lo que se puede`() {
        val a = app()
        val w = a.calendarWeek("2026-11-19")
        assertEquals("Esta semana, del 16 al 22", w.title)
        assertEquals(listOf("Lun 16", "Mar 17", "Mié 18", "Jue 19", "Vie 20", "Sáb 21", "Dom 22"), w.days.map { it.label })
        val month = a.month(2026, 11).weeks.flatten().associateBy { it.date }
        for (d in w.days) assertEquals(month.getValue(d.date).planned.map { it.title }, d.sessions.map { it.title }, d.label)
        assertTrue(w.days.flatMap { it.sessions }.all { it.movable && !it.done })
        assertEquals("Descanso", w.days.first { it.sessions.isEmpty() }.empty)
        assertTrue(w.totals.startsWith("Cardio 0 de ") && "Fuerza 0 de " in w.totals, w.totals)
        // Hecha: ya no se mueve y suma
        val first = w.days.first().sessions.first()
        a.markDone(monday.toString(), first.sport)
        val after = a.calendarWeek(monday.toString()).days.first().sessions.first()
        assertTrue(after.done && !after.movable)
    }

    @Test fun `entre dos meses dice los dos, y lo pasado no se mueve`() {
        val a = app(LocalDate(2026, 12, 3))
        assertEquals("Esta semana, del 30 de noviembre al 6 de diciembre", a.calendarWeek("2026-12-03").title)
        assertFalse(a.calendarWeek("2026-12-03").days.first { it.date == "2026-11-30" }.sessions.any { it.movable })
        assertEquals("Semana del 7 al 13", a.calendarWeek("2026-12-10").title)
        // Mover desde la semana hace lo mismo que desde el día
        val week = a.calendarWeek("2026-12-10")
        val from = week.days.first { it.sessions.isNotEmpty() }
        val to = week.days.first { it.sessions.isEmpty() }
        a.moveSession(from.date, from.sessions.first().slot!!, to.date)
        assertTrue(a.calendarWeek("2026-12-10").days.first { it.date == to.date }.sessions.any { it.title == from.sessions.first().title })
    }
}
