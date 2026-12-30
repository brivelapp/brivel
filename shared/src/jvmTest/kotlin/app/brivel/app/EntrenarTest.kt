package app.brivel.app

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * UX T4, Entrenar: el descanso en el núcleo (R4 P-04 base y P-05), «Deshacer» de «Serie hecha» y de «Saltar» (R4 P-02),
 * Hoy con la fuerza a medias (R3b C7), el borrador del editor de rutina (decisión 6 del director) y «Tus ejercicios»
 * (R3b C6). Lunes 19 de octubre de 2026 con la rutina «Torso»: press (3 series, 120 s de descanso) y plancha (2 series).
 */
class EntrenarTest {
    private val today = LocalDate(2026, 10, 19)  // lunes
    private val date = today.toString()
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running"), days = mapOf("MON" to 60, "WED" to 60, "SAT" to 90))
    private val press = "Press de banca con mancuernas"
    private val torso = Routine("", "Torso", listOf(RoutineExercise(press, 3, 6, 10), RoutineExercise("Plancha frontal", 2, 20, 40)),
        days = listOf("MON"), rir = 1, since = "")
    private var now = 1_000_000L

    /** La app con la rutina; con el mismo `store`, como al recargar la web o volver a abrir la app. */
    private fun app(store: MemoryStore = MemoryStore(), routine: Boolean = true) = BrivelApp(store, MemoryStore(), { today }).apply {
        nowMillis = { now }
        if (needsOnboarding) {
            saveProfile(profile)
            setGoal(GoalKind.FITNESS)
            if (routine) saveRoutine(torso)
        }
    }

    private fun BrivelApp.act(action: BrivelApp.() -> Unit): String? {
        forgetUndo()
        action()
        return undoText
    }

    @Test fun `startRest y restEnd empiezan el descanso a mano, que sobrevive a recargar y se ajusta y se salta`() {
        val store = MemoryStore()
        val a = app(store)
        assertNull(a.restEnd(date))
        a.startRest(date, 90)
        assertEquals(now + 90_000L, a.restEnd(date))
        assertNull(a.restEnd("2026-10-20"))
        assertEquals(now + 90_000L, app(store).restEnd(date))  // cerrar y abrir la app
        a.adjustRest(15)
        assertEquals(now + 105_000L, a.restEnd(date))
        a.skipRest()
        assertNull(app(store).restEnd(date))
    }

    @Test fun `«Serie hecha» empieza el descanso, que sobrevive a cerrar la app y se ajusta`() {
        val store = MemoryStore()
        val a = app(store)
        val seconds = a.strengthScreen(date)!!.exercises.first().restSeconds
        assertTrue(seconds > 0)
        assertNull(a.rest(date))

        assertEquals("$press: serie 1 apuntada", a.act { setDone(date, press, 1, 20.0, 8, null) })
        assertEquals(RestState(date, press, 1, now + seconds * 1000L, seconds), a.rest(date))
        assertNull(a.rest("2026-10-20"))  // es de esa sesión

        // Recargar o volver a abrir: el mismo descanso, contado desde su final (no desde lo que quedaba)
        now += 30_000
        val again = app(store)
        assertEquals(a.rest(date), again.rest(date))
        again.adjustRest(15)
        assertEquals(1_000_000L + (seconds + 15) * 1000L, again.rest(date)!!.endsAt)
        again.adjustRest(-15 * 100)  // quitar más de lo que queda: acaba ya
        assertEquals(now, again.rest(date)!!.endsAt)
        again.adjustRest(15)  // ya acabado no vuelve
        assertEquals(now, again.rest(date)!!.endsAt)

        // Acabado sigue ahí un rato, para decir hace cuánto; luego se olvida
        assertEquals("Descanso terminado hace 1:40", restOverText(100))
        now += REST_KEEP_SECONDS * 1000L - 1
        assertNotNull(again.rest(date))
        now += 1
        assertNull(again.rest(date))
        assertNull(restOverText(REST_KEEP_SECONDS))
    }

    @Test fun `«Deshacer» de «Serie hecha» quita la serie y el descanso, y devuelve el de antes`() {
        val a = app()
        a.setDone(date, press, 1, 20.0, 8, null)
        val first = a.rest(date)
        val before = a.data
        now += 200_000  // el primer descanso ya acabó
        a.act { setDone(date, press, 2, 20.0, 8, null) }
        assertEquals(2, a.rest(date)!!.set)

        assertEquals(UNDONE_TEXT, a.undo())
        assertEquals(before, a.data)
        assertEquals(first, a.rest(date))
        assertEquals(NextSet(0, 2), a.resumeSet(date))  // se sigue por la serie deshecha
    }

    @Test fun `«Saltar» se deshace con lo que le quede al descanso`() {
        val a = app()
        a.setDone(date, press, 1, 20.0, 8, null)
        val rest = a.rest(date)
        assertEquals(REST_SKIPPED, a.act { skipRest() })
        assertNull(a.rest(date))
        now += 5_000
        a.undo()
        assertEquals(rest, a.rest(date))
    }

    @Test fun `«Borrar la serie» es el camino fijo de «Serie hecha», se va con su descanso y se deshace`() {
        val a = app()
        a.setDone(date, press, 1, 20.0, 8, null)
        a.setDone(date, press, 2, 22.5, 8, null)
        assertEquals("$press: serie 2 borrada", a.act { deleteSet(date, press, 2) })
        assertEquals(listOf(1), a.strengthScreen(date)!!.exercises.first().done.map { it.set })
        assertNull(a.rest(date))
        a.undo()
        assertEquals(listOf(1, 2), a.strengthScreen(date)!!.exercises.first().done.map { it.set })
        assertEquals(2, a.rest(date)!!.set)
        // Borrar una anterior: el descanso sigue y pasa a la serie que ahora tiene ese número
        a.deleteSet(date, press, 1)
        assertEquals(1, a.rest(date)!!.set)
    }

    @Test fun `sin descanso en mitad de una superserie ni al acabar la sesión`() {
        val a = app(routine = false)
        a.startWorkout(null)
        a.addWorkoutExercise("Sentadilla con barra")
        a.addWorkoutExercise("Remo con mancuerna")
        a.linkWorkoutExercise("Remo con mancuerna", true)
        a.setDone(date, "Sentadilla con barra", 1, 60.0, 8, null)
        assertNull(a.rest(date))  // toca el remo, sin descanso
        assertEquals(NextSet(1, 1), a.resumeSet(date))  // al volver, el remo: no la primera pendiente
        a.setDone(date, "Remo con mancuerna", 1, 20.0, 10, null)
        assertNotNull(a.rest(date))  // al acabar la ronda, sí
        assertEquals(NextSet(0, 2), a.resumeSet(date))

        val b = app()
        for (s in 1..3) b.setDone(date, press, s, 20.0, 8, null)
        b.setDone(date, "Plancha frontal", 1, null, 30, null)
        assertNotNull(b.rest(date))
        b.setDone(date, "Plancha frontal", 2, null, 30, null)
        assertNull(b.rest(date))  // sesión completa
        assertNull(b.resumeSet(date))
    }

    @Test fun `Hoy dice «Seguir, 1 de 5 series» con la fuerza a medias y «Hecha» solo con todas o con «La he hecho»`() {
        val a = app()
        assertEquals("Entrenar ahora", a.strengthAction(date))
        a.setDone(date, press, 1, 20.0, 8, null)
        assertEquals("Seguir · 1 de 5 series", a.strengthAction(date))
        assertFalse("strength" in a.day(date).doneSports)
        for (s in 2..3) a.setDone(date, press, s, 20.0, 8, null)
        a.setDone(date, "Plancha frontal", 1, null, 30, null)
        assertEquals("Seguir · 4 de 5 series", a.strengthAction(date))
        assertFalse("strength" in a.day(date).doneSports)  // la mayoría ya no basta (UX-R03b-015)
        a.setDone(date, "Plancha frontal", 2, null, 30, null)
        assertTrue("strength" in a.day(date).doneSports)
        assertEquals("Ver las series", a.strengthAction(date))

        val b = app()
        b.setDone(date, press, 1, 20.0, 8, null)
        b.markDone(date, "strength")
        assertEquals("Ver las series", b.strengthAction(date))

        // Un entreno libre con 1 de 3 series tampoco está hecho
        val c = app(routine = false)
        c.startWorkout(null)
        c.addWorkoutExercise("Sentadilla con barra")
        c.setDone(date, "Sentadilla con barra", 1, 60.0, 8, null)
        assertFalse("strength" in c.day(date).doneSports)
        assertEquals("Seguir · 1 de 3 series", c.strengthAction(date))
    }

    @Test fun `el entreno cuenta su tiempo, se pausa al salir y se termina con lo apuntado`() {
        val store = MemoryStore()
        val a = app(store)
        assertEquals(StrengthButtons("Entrenar ahora", STRENGTH_AFTER, null), a.strengthButtons(date))
        a.beginTraining(date)
        now += 12 * 60_000
        assertEquals("Entrenando · 12 min", a.trainingText(date))
        assertEquals("Entrenando · 12 min", app(store).trainingText(date))  // cerrar y abrir la app
        assertFailsWith<IllegalArgumentException> { a.finishTraining(date) }  // sin series no hay nada que guardar
        a.setDone(date, press, 1, 20.0, 8, null)
        a.pauseTraining()
        assertNull(a.trainingText(date))
        now += 60 * 60_000  // una hora fuera no cuenta
        a.beginTraining(date)
        assertEquals("Entrenando · 12 min", a.trainingText(date))
        assertEquals(StrengthButtons("Seguir · 1 de 5 series", null, StrengthHalf(1, 5)), a.strengthButtons(date))

        assertEquals("Fuerza guardada: 1 serie", a.act { finishTraining(date) })
        assertTrue("strength" in a.day(date).doneSports)
        assertNull(a.strengthHalf(date))
        assertNull(a.trainingText(date))
        assertNull(a.rest(date))
        a.undo()
        assertEquals(StrengthHalf(1, 5), a.strengthHalf(date))
        assertNull(a.trainingText(date))
        a.beginTraining(date)
        assertEquals("Entrenando · 12 min", a.trainingText(date))
    }

    @Test fun `abrir la fuerza sin apuntar nada no deja un entreno en marcha`() {
        val store = MemoryStore()
        val a = app(store)
        a.beginTraining(date)
        a.closeStrength()
        assertNull(store.read("brivel.training"))
        a.beginTraining("2026-10-20")  // otro día no cuenta
        assertNull(store.read("brivel.training"))
    }

    @Test fun `una fuerza a medias se cierra sola al pasar el día`() {
        val store = MemoryStore()
        val a = app(store)
        a.setDone(date, press, 1, 20.0, 8, null)
        assertFalse("strength" in a.day(date).doneSports)
        val tomorrow = BrivelApp(store, MemoryStore(), { LocalDate(2026, 10, 20) })
        assertTrue("strength" in tomorrow.day(date).doneSports)
        assertEquals(StrengthButtons("Ver las series", null, null), tomorrow.strengthButtons(date))
    }

    @Test fun `«Ya la he hecho» se guarda tal cual o corregida, sin descanso, y se deshace`() {
        val a = app()
        val rows = a.strengthDoneRows(date)
        assertEquals(listOf(press, "Plancha frontal"), rows.map { it.exercise })
        assertEquals(listOf(3, 2), rows.map { it.sets })
        assertTrue(rows[1].timed)
        val fixed = listOf(rows[0].copy(weightKg = 42.5, reps = 9), rows[1].copy(sets = 0))
        assertEquals("3 × 9 · 42,5 kg", doneRowText(fixed[0]))
        assertEquals("No lo hice", doneRowText(fixed[1]))
        assertEquals("Fuerza guardada: 3 series", a.act { saveStrengthDone(date, fixed) })
        assertEquals(List(3) { 42.5 to 9 }, a.strengthScreen(date)!!.exercises.first().done.map { it.weightKg to it.reps })
        assertTrue("strength" in a.day(date).doneSports)
        assertNull(a.rest(date))
        a.undo()
        assertEquals(STRENGTH_AFTER, a.strengthButtons(date).after)
        assertFailsWith<IllegalArgumentException> { a.saveStrengthDone(date, rows.map { it.copy(sets = 0) }) }
        a.saveStrengthDone(date, rows)
        assertTrue("strength" in a.day(date).doneSports)
        assertFalse(a.isMarkedDone(date, "strength"))  // con todas las series no hace falta la marca a mano
    }

    @Test fun `un día pasado sin apuntar solo ofrece «Ya la he hecho»`() {
        val store = MemoryStore()
        app(store)
        val tomorrow = BrivelApp(store, MemoryStore(), { LocalDate(2026, 10, 20) })
        val b = tomorrow.strengthButtons(date)
        assertNull(b.open)
        assertEquals(STRENGTH_AFTER, b.after)
    }

    @Test fun `el borrador del editor de rutina sobrevive a cerrar y se va al guardar, al descartar o al borrar`() {
        val store = MemoryStore()
        val a = app(store, routine = false)
        assertEquals(NEW_ROUTINE, a.routineToEdit(""))
        a.saveRoutineDraft(NEW_ROUTINE)  // sin cambios no hay borrador
        assertTrue(a.routineDraftList.isEmpty())

        val draft = NEW_ROUTINE.copy(name = "Pierna", exercises = listOf(RoutineExercise("Sentadilla con barra", 3, 6, 10)), days = listOf("MON"))
        a.saveRoutineDraft(draft)
        assertEquals(draft, app(store).routineToEdit(""))  // otra vez abierta: lo escrito sigue
        assertEquals(listOf(draft), a.routineDraftList)

        val saved = a.saveRoutine(draft)
        assertTrue(a.routineDraftList.isEmpty())
        assertEquals(saved, a.routineToEdit(saved.id))

        // Editar una guardada: su borrador, aparte del de la nueva; igual que lo guardado ya no es borrador
        a.saveRoutineDraft(saved.copy(name = "Pierna dura"))
        a.saveRoutineDraft(NEW_ROUTINE.copy(name = "Torso"))
        assertEquals(setOf("Pierna dura", "Torso"), a.routineDraftList.map { it.name }.toSet())
        a.saveRoutineDraft(saved)
        assertEquals(listOf("Torso"), a.routineDraftList.map { it.name })
        a.discardRoutineDraft("")
        assertTrue(a.routineDraftList.isEmpty())

        a.saveRoutineDraft(saved.copy(name = "Otra"))
        a.deleteRoutine(saved.id)
        assertTrue(a.routineDraftList.isEmpty())
        a.saveRoutineDraft(draft)
        a.deleteAll()
        assertTrue(a.routineDraftList.isEmpty())
    }

    @Test fun `el editor avisa antes de quitarle un día a otra rutina`() {
        val a = app()
        val pierna = NEW_ROUTINE.copy(name = "Pierna", exercises = listOf(RoutineExercise("Sentadilla con barra", 3, 6, 10)), days = listOf("WED", "MON"))
        assertEquals(listOf("El lunes era de «Torso»: al guardar, pasa a «Pierna»."), a.routineDayNotes(pierna))
        assertEquals(listOf("El lunes era de «Torso»: al guardar, pasa a esta."), a.routineDayNotes(pierna.copy(name = " ")))
        val torsoSaved = a.routines.single()
        assertTrue(a.routineDayNotes(torsoSaved).isEmpty())  // sus propios días no
    }

    @Test fun `«Tus ejercicios», del más reciente al más antiguo, y lo de este dispositivo se borra con todo`() {
        val a = app()
        a.logSet("2026-10-12", "Sentadilla con barra", 1, 60.0, 8, null)
        a.logSet("2026-10-14", "Remo con mancuerna", 1, 20.0, 8, null)
        a.setDone(date, press, 1, 20.0, 8, null)
        assertEquals(listOf(MyExercise(press, date), MyExercise("Remo con mancuerna", "2026-10-14"),
            MyExercise("Sentadilla con barra", "2026-10-12")), a.myExercises())

        assertNotNull(a.rest(date))
        a.deleteAll()
        assertNull(a.rest(date))
    }
}
