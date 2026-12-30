package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * UX T3, «Hoy y Calendario» (auditoría del 2026-12-03, R3a): «Tu cuerpo hoy» con su porqué (P1), cada widget con su
 * destino (P2), mover con intercambio en una hoja (P4), «¿Tienes reloj?» una sola vez (P7) y la línea del plan entero sin
 * calcularlo (P8).
 */
class HoyCalendarioTest {
    private val monday = LocalDate(2026, 10, 19)
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running"), days = mapOf("MON" to 60, "TUE" to 45, "WED" to 60, "THU" to 45, "FRI" to 60, "SAT" to 90, "SUN" to 60))

    private fun app(today: LocalDate = monday, store: KeyValueStore = MemoryStore(), kind: GoalKind = GoalKind.FITNESS) =
        BrivelApp(store, MemoryStore(), { today }).apply {
            if (needsOnboarding) {
                saveProfile(profile)
                setGoal(kind, if (kind == GoalKind.RACE) RaceInfo("Media de Valencia", "running", "2027-02-14", distanceKm = 21.1) else null)
            }
        }

    // ------------------------------------------------------------ P1 · «Tu cuerpo hoy»

    @Test fun `con sesión, una línea corta arriba y el porqué detrás, sin repetir la sesión (UX-R01-001, Gabriel 2026-12-29)`() {
        for (kind in listOf(GoalKind.FITNESS, GoalKind.STRENGTH, GoalKind.HEALTH, GoalKind.RACE)) for (offset in 0 until 14) {
            val t = app(monday.plusDays(offset), kind = kind).todayScreen()
            val tag = "$kind +$offset: ${t.stateTitle}"
            assertTrue(t.stateTitle.isNotBlank() && t.stateTitle.length <= 45, "$tag no cabe en una línea")
            if (t.day.items.isEmpty()) { assertTrue(t.why.isEmpty(), tag); continue }
            assertTrue(t.why.isNotEmpty(), "$tag sin el porqué")
            assertTrue(t.day.items.none { it.title.lowercase() in t.stateTitle.lowercase() }, "$tag repite la sesión")
            // Lo que cambia el día va a la vista, nunca detrás de «Por qué»
            assertEquals(t.day.adjustments.isNotEmpty(), t.stateDetail.isNotEmpty(), tag)
        }
    }

    @Test fun `la semana en tres cifras, y el domingo sin mañana`() {
        val t = app().todayScreen()
        assertEquals(listOf("Cardio", "Fuerza", "Mañana"), t.figures.map { it.label })
        assertEquals("de ${t.weekTarget}", t.figures[0].note)
        assertEquals("de ${t.strengthDays}", t.figures[1].note)
        assertEquals("martes", t.figures[2].note)
        assertTrue(t.figures.all { it.spoken.isNotBlank() })
        assertTrue(app(monday.plusDays(6)).todayScreen().figures.none { it.label == "Mañana" })
        assertTrue(t.why.any { it.text.startsWith("Primera semana.") && it.evidence == "Inferencia" }, t.why.toString())
    }

    @Test fun `los ejercicios de la sesión, en una línea y con el nombre corto`() {
        assertEquals("4 ejercicios: sentadilla frontal, peso muerto, zancada y posición hueca", exercisesBrief(listOf(
            "Sentadilla frontal con barra: 3 × 8", "Peso muerto con barra: 3 × 8", "Zancada caminando con mancuernas: 3 × 10", "Posición hueca (hollow): 3 × 30 s")))
        assertEquals("1 ejercicio: remo", exercisesBrief(listOf("Remo con mancuerna: 3 × 10")))
        // De los 1.310, ninguno se queda sin nombre ni a medias
        for (name in LIBRARY.keys) assertTrue(exercisesBrief(listOf("$name: 3 × 8")).substringAfter(": ").let { it.length > 2 && "(" !in it && ")" !in it }, name)
    }

    @Test fun `ningún texto de Hoy dice «ajustado» sin respuestas ni reloj (UX-R01-002)`() {
        for (offset in 0 until 7) {
            val t = app(monday.plusDays(offset)).todayScreen()
            val all = listOf(t.stateTitle, t.readinessNote) + (t.stateDetail + t.why).map { it.text }
            assertTrue(all.none { "ajustad" in it.lowercase() }, all.toString())
            assertEquals(t.askReadiness, t.why.any { it.text == READINESS_ASK })  // para qué sirven las preguntas, en «Por qué»
        }
    }

    @Test fun `al responder, dice lo respondido y si la sesión cambia, y se puede cambiar la respuesta`() {
        val a = app()
        assertTrue(a.todayScreen().askReadiness)
        a.answerReadiness(5, 5, 5)
        val good = a.todayScreen()
        assertFalse(good.askReadiness)
        assertTrue(good.day.adjustments.isEmpty())
        assertEquals("Tus respuestas, de 1 (mal) a 5 (bien): sueño 5, energía 5 y agujetas 5. La sesión queda como estaba.", good.readinessNote)
        assertEquals(Readiness(5, 5, 5), good.readinessAnswers)
        a.answerReadiness(1, 2, 2)  // «Cambiar mis respuestas»
        val bad = a.todayScreen()
        assertEquals(Tone.CAUTION, bad.tone)
        assertTrue(bad.stateTitle.startsWith("Hoy toca bajar el ritmo") || bad.stateTitle == "Hoy toca descansar", bad.stateTitle)
        assertEquals("Tus respuestas, de 1 (mal) a 5 (bien): sueño 1, energía 2 y agujetas 2.", bad.readinessNote)
    }

    @Test fun `tras «Hoy no puedo» dice que hoy no entrenas y adónde va la sesión, no «Hoy descansas» (UX-R03A-002)`() {
        val a = app()
        val before = a.todayScreen()
        assertTrue(before.day.items.isNotEmpty())
        a.changeDay(monday.toString(), 0)
        val t = a.todayScreen()
        assertEquals("Hoy no entrenas", t.stateTitle)
        assertEquals(Tone.REST, t.tone)
        assertTrue(t.stateDetail.isNotEmpty() && t.stateDetail.all { "pasa al" in it.text || "no cabe" in it.text }, t.stateDetail.toString())
        assertEquals("", t.readinessNote)
        // «Prefiero entrenar hoy» lo deshace: vuelve el porqué
        a.changeDay(monday.toString(), 60)
        assertNotEquals("Hoy no entrenas", a.todayScreen().stateTitle)
    }

    // ------------------------------------------------------------ P2 · cada widget abre su sitio

    @Test fun `cada widget lleva a su sitio y, sin datos, a la conexión de la plataforma`() {
        val a = app()
        listOf("sleep", "hrv", "steps", "weight", "form", "nextRace", "badge").forEach { a.addWidget(it, false) }
        val w = a.todayWidgets().associateBy { it.key }
        assertEquals("/calendario/$monday", w.getValue("week").target)
        assertEquals(CONNECT_ROUTE, w.getValue("sleep").target)  // sin reloj: Health Connect o Apple Salud
        assertEquals(CONNECT_ROUTE, w.getValue("hrv").target)
        assertEquals("/perfil/ajustes/intervals", w.getValue("form").target)
        assertEquals("/progreso/medidas", w.getValue("weight").target)
        assertEquals("/perfil/objetivo", w.getValue("nextRace").target)
        assertEquals("/progreso/medallas", w.getValue("badge").target)
        // La web cambia la conexión (Garmin) y con datos del reloj cada métrica abre la suya
        val web = app().apply { connectRoute = "/perfil/ajustes/garmin"; addWidget("sleep", false) }
        assertEquals("/perfil/ajustes/garmin", web.todayWidgets().single { it.key == "sleep" }.target)
        web.importHealth(HealthSnapshot("Health Connect", days = (0 until 30).map { DailyHealth(monday.plusDays(-it).toString(), sleepMinutes = 420.0) },
            workouts = emptyList(), syncedAt = monday.toString()))
        assertEquals("/progreso/cuerpo/sleep", web.todayWidgets().single { it.key == "sleep" }.target)
    }

    // ------------------------------------------------------------ P4 · mover con intercambio

    /** Dos días de esta semana, desde hoy, con una sesión del mismo hueco cada uno. */
    private fun BrivelApp.sameSlot(): Triple<String, String, String> {
        val days = (0..6).map { monday.plusDays(it).toString() }
        for (d in days) for (item in day(d).items) {
            val other = days.firstOrNull { o -> o != d && day(o).items.any { it.slot == item.slot } } ?: continue
            return Triple(d, item.slot, other)
        }
        error("La semana de prueba no tiene dos sesiones del mismo hueco")
    }

    @Test fun `la hoja enseña todos los días que quedan, los ocupados para intercambiar y lo que no se puede, con su motivo`() {
        val a = app()
        val (from, slot, other) = a.sameSlot()
        val sheet = a.moveSheet(from, slot)
        assertEquals("Mover «${a.day(from).items.first { it.slot == slot }.title}»", sheet.title)
        assertTrue(sheet.text.startsWith("Del ") && "si intercambias, la otra sesión pasa al" in sheet.text, sheet.text)
        assertEquals((0..6).map { monday.plusDays(it).toString() }.filter { it != from } + "2026-10-26", sheet.days.map { it.date })
        val swap = sheet.days.single { it.date == other }
        assertEquals(MOVE_SWAP, swap.action)
        assertTrue(swap.note.endsWith(": pasa al ${weekdayInText(from)} ${LocalDate.parse(from).day}"), swap.note)
        for (d in sheet.days.dropLast(1)) {  // los de esta semana: con otra del mismo hueco, intercambiar; si no, mover
            assertEquals(if (a.day(d.date).items.any { it.slot == slot }) MOVE_SWAP else MOVE_HERE, d.action, d.toString())
        }
        val later = sheet.days.last()
        assertEquals("Lunes 26 y después", later.day)
        assertNull(later.action)
        assertEquals(sheet.days.filter { it.action != null }.map { it.date }, a.moveTargets(from, slot))
        // Un día pasado no ofrece nada
        val thursday = app(monday.plusDays(3))
        val past = (0..2).map { monday.plusDays(it).toString() }.first { thursday.day(it).items.isNotEmpty() }
        assertTrue(thursday.moveSheet(past, thursday.day(past).items.first().slot).days.all { it.action == null })
    }

    @Test fun `intercambiar pasa cada sesión al día de la otra y se deshace (UX-R03A-001)`() {
        val a = app()
        val (from, slot, other) = a.sameSlot()
        val mine = a.day(from).items.first { it.slot == slot }
        val theirs = a.day(other).items.first { it.slot == slot }
        val before = a.data
        a.forgetUndo()
        a.moveSession(from, slot, other)
        assertEquals("${SPORT_LABEL[mine.sport]}: intercambiada con la del ${weekdayInText(other)}", a.undoText)
        assertEquals(mine.title, a.day(other).items.single { it.slot == slot }.title)
        assertEquals(theirs.title, a.day(from).items.single { it.slot == slot }.title)
        assertEquals(from, a.day(other).items.single { it.slot == slot }.movedFrom)
        assertEquals(other, a.day(from).items.single { it.slot == slot }.movedFrom)
        assertEquals(UNDONE_TEXT, a.undo())
        assertEquals(before, a.data)
        // Intercambiar otra vez las devuelve a su día: sin cambios guardados
        a.moveSession(from, slot, other)
        a.moveSession(other, slot, from)
        assertTrue(a.data.moves.isEmpty(), a.data.moves.toString())
        assertEquals(mine.title, a.day(from).items.single { it.slot == slot }.title)
    }

    @Test fun `una sesión ya hecha no se intercambia`() {
        val a = app()
        val (from, slot, _) = a.sameSlot()
        val today = monday.toString()
        if (from == today) return
        val todays = a.day(today).items.firstOrNull { it.slot == slot } ?: return
        a.markDone(today, todays.sport)
        val row = a.moveSheet(from, slot).days.single { it.date == today }
        assertNull(row.action)
        assertTrue(row.note.endsWith(": ya hecha"), row.note)
    }

    // ------------------------------------------------------------ P7 · «¿Tienes reloj?» y el último destino

    @Test fun `la invitación a conectar sale una vez, se cierra para siempre en el dispositivo y no sale con algo conectado`() {
        val store = MemoryStore()
        val a = app(store = store)
        assertTrue(a.connectInvite)
        a.closeConnectInvite()
        assertFalse(a.connectInvite)
        assertFalse(app(store = store).connectInvite)  // otra vez abierta, sigue cerrada
        assertFalse(store.read("brivel.data")!!.contains("connect"))  // no va en lo que se sincroniza
        a.deleteAll()
        assertTrue(BrivelApp(store, MemoryStore(), { monday }).connectInvite)
        val linked = app().apply { importHealth(HealthSnapshot("Apple Salud", days = emptyList(), workouts = emptyList(), syncedAt = monday.toString())) }
        assertFalse(linked.connectInvite)
    }

    @Test fun `el último destino de «Enviar al reloj» se recuerda en el dispositivo`() {
        val store = MemoryStore()
        val a = app(store = store)
        assertNull(a.watchDestination)
        a.watchDestination = "healthconnect"
        assertEquals("healthconnect", app(store = store).watchDestination)
        a.deleteAll()
        assertNull(BrivelApp(store, MemoryStore(), { monday }).watchDestination)
    }

    // ------------------------------------------------------------ P8 · el Calendario sin el plan entero

    @Test fun `la línea del plan entero es la misma sin calcular el plan`() {
        for (kind in listOf(GoalKind.FITNESS, GoalKind.RACE)) for (offset in listOf(0, 3, 40)) {
            val a = app(monday.plusDays(offset), kind = kind)
            val subtitle = assertNotNull(a.planSubtitle())
            assertTrue(a.planOverview()!!.subtitle.startsWith(subtitle) && subtitle.length <= 60, "$kind +$offset: $subtitle")
        }
        val own = BrivelApp(MemoryStore(), MemoryStore(), { monday }).apply { saveProfile(UserProfile(birthYear = 1990)); setGoal(GoalKind.OWN) }
        assertNull(own.planSubtitle())
    }
}
