package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Deshacer (UX T2; decisión 1 del director del 2026-12-05, R4 P-02 y R3a P6): cada acción reversible deja su aviso y
 * `undo()` devuelve lo de antes, solo lo de esa acción, con las pantallas guardadas (BrivelApp.cached) al día.
 */
class UndoTest {
    private val today = LocalDate(2026, 10, 22)  // jueves
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running", "cycling"), days = mapOf("MON" to 60, "TUE" to 60, "THU" to 75, "SAT" to 90, "SUN" to 60))

    private fun app(store: KeyValueStore = MemoryStore()) = BrivelApp(store, MemoryStore(), { today }).apply {
        if (needsOnboarding) { saveProfile(profile); setGoal(GoalKind.FITNESS) }
    }

    /** Como hace cada app: olvida lo anterior, hace la acción y devuelve el aviso con «Deshacer», o null si no se deshace. */
    private fun BrivelApp.act(action: BrivelApp.() -> Unit): String? {
        forgetUndo()
        action()
        return undoText
    }

    /** Lo que ve cada pantalla, para comparar antes y después. */
    private fun BrivelApp.screens(): List<Any?> = listOf(todayScreen(), todayWidgets(), progress(), month(2026, 10),
        planOverview(), day(today.toString()), day("2026-10-24"))

    /** Deshacer deja todo como antes de la acción, y como lo calcularía la app recién abierta (sin nada guardado de antes). */
    private fun assertUndone(store: MemoryStore, a: BrivelApp, before: AppData, screens: List<Any?>) {
        assertEquals(UNDONE_TEXT, a.undo())
        assertNull(a.undoText)
        assertEquals(before, a.data)
        assertEquals(screens, a.screens())
        assertEquals(app(store).screens(), a.screens())
        assertFailsWith<IllegalStateException> { a.undo() }  // una sola vez
    }

    @Test fun `«La he hecho» y «No la hice» se deshacen`() {
        val store = MemoryStore()
        val a = app(store)
        val item = a.day(today.toString()).items.first()
        val (before, screens) = a.data to a.screens()

        assertEquals("${SPORT_LABEL[item.sport]}: hecha", a.act { markDone(today.toString(), item.sport) })
        assertTrue(a.isMarkedDone(today.toString(), item.sport))
        assertTrue(item.sport in a.day(today.toString()).doneSports)  // la caché ya lo ve hecho
        assertUndone(store, a, before, screens)
        assertFalse(a.isMarkedDone(today.toString(), item.sport))

        // El camino sin prisa: «No la hice», que también se deshace
        a.markDone(today.toString(), item.sport)
        val done = a.data
        assertEquals("${SPORT_LABEL[item.sport]}: pendiente", a.act { unmarkDone(today.toString(), item.sport) })
        assertFalse(a.isMarkedDone(today.toString(), item.sport))
        a.undo()
        assertEquals(done.manualDone, a.data.manualDone)
    }

    @Test fun `«Hoy no puedo» dice adónde pasa cada sesión y se deshace`() {
        val store = MemoryStore()
        val a = app(store)
        val items = a.day(today.toString()).items
        assertTrue(items.isNotEmpty())
        val (before, screens) = a.data to a.screens()

        val text = a.act { changeDay(today.toString(), 0) }!!
        assertTrue(text.startsWith("Hoy no entrenas. "), text)
        assertEquals(items.size, text.split(". ").size - 1, text)  // una frase por sesión que había hoy
        assertTrue(a.day(today.toString()).items.isEmpty())
        assertUndone(store, a, before, screens)
        assertEquals(items, a.day(today.toString()).items)
    }

    @Test fun `el texto de «Hoy no puedo» sale de comparar la semana`() {
        val a = app()
        val monday = mondayOf(today)
        val week = { date: String, sports: List<String> ->
            WeekView(monday.toString(), (0..6).map { d ->
                val day = monday.plusDays(d).toString()
                val item = PlanItem("", "", "Sesión", "", "", 30, emptyList(), emptyList(), null, emptyList(), false, "")
                a.day(day).copy(date = day, items = if (day == date) sports.map { item.copy(sport = it) } else emptyList())
            }, 0, 0, emptyList(), emptyList(), null, false)
        }
        val before = week("2026-10-22", listOf("strength", "running"))
        val after = week("2026-10-24", listOf("strength"))
        assertEquals("Hoy no entrenas. La fuerza pasa al sábado. La carrera no cabe en lo que queda de semana",
            dayChangeText("2026-10-22", 0, "2026-10-22", before, after))
        assertEquals("El viernes no entrenas", dayChangeText("2026-10-23", 0, "2026-10-22", before, after))
        assertEquals("El sábado entrenas: Sesión", dayChangeText("2026-10-24", 45, "2026-10-22", before, after))
    }

    @Test fun `«Prefiero entrenar» un día de descanso se deshace`() {
        val store = MemoryStore()
        val a = app(store)
        val rest = (0..3).map { a.day(today.plusDays(it).toString()) }.first { it.items.isEmpty() && a.canChangeDay(it.date) }
        val (before, screens) = a.data to a.screens()

        val text = a.act { changeDay(rest.date, minutesToTrain(rest)) }!!
        assertTrue(text.matches(Regex("El \\p{L}+ entrenas(: .+)?")), text)
        assertNotEquals(before.weekChanges, a.data.weekChanges)
        assertUndone(store, a, before, screens)
    }

    @Test fun `mover una sesión se deshace y vuelve a su día`() {
        val store = MemoryStore()
        val a = app(store)
        val from = (0..3).map { today.plusDays(it).toString() }.first { a.day(it).items.isNotEmpty() }
        val item = a.day(from).items.first()
        val to = a.moveTargets(from, item.slot).first()
        val (before, screens) = a.data to a.screens()

        val text = a.act { moveSession(from, item.slot, to) }!!
        assertTrue(text.startsWith("${SPORT_LABEL[item.sport]}: movida al "), text)
        assertUndone(store, a, before, screens)
        assertEquals(item, a.day(from).items.first { it.slot == item.slot })

        a.moveSession(from, item.slot, to)
        assertEquals("${SPORT_LABEL[item.sport]}: devuelta a su día", a.act { moveSession(to, item.slot, from) })
    }

    @Test fun `quitar un widget se deshace en su sitio y con su tamaño`() {
        val store = MemoryStore()
        val a = app(store)
        a.addWidget("sleep", wide = false)
        a.addWidget("steps", wide = true)
        val (slots, screens) = a.widgetSlots to a.screens()

        assertEquals("Sueño: quitado de Hoy", a.act { removeWidget("sleep") })
        assertTrue(a.widgetSlots.none { it.key == "sleep" })
        a.undo()
        assertEquals(slots, a.widgetSlots)  // en medio de los otros, no al final, y medio
        assertEquals(screens, a.screens())
        assertEquals(slots, app(store).widgetSlots)
    }

    @Test fun `quitar un ejercicio sin series se deshace y con series no`() {
        val a = app()
        a.startWorkout(null)
        a.addWorkoutExercise("Sentadilla con barra")
        a.addWorkoutExercise("Remo con barra")
        val before = a.data

        assertEquals("Remo con barra: quitado del entreno", a.act { removeWorkoutExercise("Remo con barra") })
        a.undo()
        assertEquals(before.workouts, a.data.workouts)

        // Con series apuntadas se pregunta antes y no hay «Deshacer»: pasado el aviso, no habría forma de recuperarlas
        a.logSet(today.toString(), "Sentadilla con barra", 1, 60.0, 8, null)
        assertNull(a.act { removeWorkoutExercise("Sentadilla con barra") })
        assertTrue(a.data.sets.none { it.exercise == "Sentadilla con barra" })
    }

    @Test fun `lo que no se deshace no deja «Deshacer», y borrar todo lo olvida`() {
        val a = app()
        assertNull(a.act { logMeasure("weight", 70.0) })
        assertFailsWith<IllegalStateException> { a.undo() }
        a.act { markDone(today.toString(), "strength") }
        a.deleteAll()
        assertNull(a.undoText)
        assertFailsWith<IllegalStateException> { a.undo() }  // nunca devuelve lo borrado
    }

    @Test fun `deshacer solo quita lo de esa acción y lo que llegó después se queda`() {
        val a = app()
        val item = a.day(today.toString()).items.first()
        a.act { markDone(today.toString(), item.sport) }
        // Mientras el aviso está en pantalla, llega una sincronización con una medida y otra sesión hecha de otro dispositivo
        val other = ManualDone(today.plusDays(-1).toString(), "running")
        a.replaceData(a.data.copy(manualDone = a.data.manualDone + other, measurements = listOf(BodyMeasure(today.toString(), "weight", 71.0))))
        a.undo()
        assertEquals(listOf(other), a.data.manualDone)
        assertEquals(71.0, a.data.measurements.single().value)
    }

    @Test fun `una medalla que gana la acción se va al deshacerla`() {
        val a = app()
        // Tres semanas con dos días de fuerza y esta con uno: hoy, la segunda, da «Fuerza al día»
        val weeks = (1..3).flatMap { w -> listOf(-7 * w - 3, -7 * w - 1) } + listOf(-3)
        a.replaceData(a.data.copy(manualDone = weeks.map { ManualDone(today.plusDays(it).toString(), "strength") }))
        val badges = a.data.badges
        a.act { markDone(today.toString(), "strength") }
        assertTrue(a.data.badges.size > badges.size, "la acción gana una medalla")
        a.undo()
        assertEquals(badges, a.data.badges)
    }
}
