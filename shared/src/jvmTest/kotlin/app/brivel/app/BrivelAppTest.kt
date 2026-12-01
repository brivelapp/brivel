package app.brivel.app

import app.brivel.engine.plusDays
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MemoryStore : KeyValueStore {
    val map = mutableMapOf<String, String>()
    override fun read(key: String) = map[key]
    override fun write(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

class BrivelAppTest {
    private val today = LocalDate(2026, 10, 22)  // jueves
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running", "cycling"), days = mapOf("MON" to 60, "TUE" to 60, "THU" to 75, "SAT" to 90, "SUN" to 60))

    private fun app(store: KeyValueStore = MemoryStore(), secrets: KeyValueStore = MemoryStore(), engine: MockEngine? = null) =
        BrivelApp(store, secrets, { today }, engine)

    @Test
    fun onboardingAsksForProfileAndGoalAndGoalCanBeAbandoned() {
        val a = app()
        assertTrue(a.needsOnboarding)
        a.saveProfile(profile)
        assertTrue(a.needsOnboarding)
        a.setGoal(GoalKind.FITNESS)
        assertFalse(a.needsOnboarding)
        assertEquals("2026-10-19", a.data.blockStart)  // el bloque empieza el lunes de esta semana
        a.abandonGoal()
        assertTrue(a.needsOnboarding)
        assertFailsWith<IllegalArgumentException> { a.setGoal(GoalKind.RACE) }  // una carrera necesita sus datos
    }

    @Test
    fun reminderIsOptInAndOnlySaysWhatIsPending() {
        val a = app()
        assertEquals(null, a.data.reminderHour)  // apagado hasta que el usuario lo active
        assertEquals(null, a.reminderText(today.toString()))  // sin objetivo no hay nada que recordar
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        a.setReminder(8)
        assertEquals(8, a.data.reminderHour)
        assertFailsWith<IllegalArgumentException> { a.setReminder(24) }
        val text = assertNotNull(a.reminderText(today.toString()))  // el jueves es día de entreno
        assertTrue("min" in text)
        assertEquals(null, a.reminderText(today.plusDays(1).toString()))  // viernes: no hay minutos, descanso
        a.day(today.toString()).items.forEach { a.markDone(today.toString(), it.sport) }
        assertEquals(null, a.reminderText(today.toString()))  // hecho: ese día ya no se avisa
        a.setReminder(null)
        assertEquals(null, a.data.reminderHour)
    }

    @Test
    fun severalChangesInAWeekKeepWhatAlreadyHappened() {
        var now = LocalDate(2026, 10, 19)  // lunes
        val store = MemoryStore()
        val a = BrivelApp(store, MemoryStore(), { now })
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        a.changeDay("2026-10-20", 0)  // lunes: el martes no puedo
        val tuesdayPlan = a.day("2026-10-21")  // lo que el miércoles tocaba tras el primer cambio
        now = LocalDate(2026, 10, 22)  // jueves: el sábado tampoco
        a.changeDay("2026-10-24", 0)
        assertEquals(1, a.data.weekChanges["2026-10-19"]!!.earlier.size)
        // El miércoles ya pasó: sigue como se veía tras el primer cambio, no como el plan original
        assertEquals(tuesdayPlan.items.map { it.title }, a.day("2026-10-21").items.map { it.title })
        assertTrue(a.day("2026-10-24").items.isEmpty())
        assertTrue(a.day("2026-10-20").items.isEmpty())
        // Dos cambios el mismo día no amontonan historial
        a.changeDay("2026-10-25", 30)
        assertEquals(1, a.data.weekChanges["2026-10-19"]!!.earlier.size)
    }

    @Test
    fun answersAdjustARaceDayWithoutAWatch() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.RACE, RaceInfo("Media", "running", "2027-01-31", distanceKm = 21.1))
        val before = a.todayScreen()
        if (before.day.items.isEmpty()) return  // hoy descanso: nada que ajustar
        assertTrue(before.askReadiness)
        a.answerReadiness(1, 2, 2)
        val after = a.todayScreen()
        assertTrue(after.day.adjustments.any { "tus respuestas" in it.text }, after.day.adjustments.toString())
        assertTrue(after.headline.startsWith("Hoy toca bajar el ritmo"), after.headline)
        assertTrue(after.day.items.none { it.kind in setOf("vo2max", "threshold", "race_specific") })
    }

    @Test
    fun todayLeavesOutTheMinutesSentenceThePlanStillHas() {
        val a = app()
        a.saveProfile(profile.copy(days = mapOf("MON" to 25)))  // 25 min a la semana: no llega a 150
        a.setGoal(GoalKind.FITNESS)
        val week = Planner(a.data, today).week(mondayOf(today))
        val note = assertNotNull(week.minutesNote)
        assertTrue(note in week.warnings + week.info, "el plan (calendario, validación) sigue diciéndolo")
        val screen = a.todayScreen()
        assertTrue(note !in screen.warnings + screen.info, "Hoy ya da la cifra: «Cardio 25 de 150 min»")
    }

    @Test
    fun minorsAreMeasuredAgainstTheirOwnWhoTarget() {
        val a = app()
        a.saveProfile(profile.copy(birthYear = 2011))  // 15 años: la OMS pide 60 al día de media
        a.setGoal(GoalKind.FITNESS)
        assertEquals(420, a.progress().weeklyTarget)  // Progreso: la OMS a su edad; Hoy enseña la semana del plan
        assertTrue("60 minutos al día" in a.progress().weeklyTargetNote)
        a.saveProfile(profile)  // 1990: adulto
        assertEquals(150, a.progress().weeklyTarget)
    }

    @Test
    fun todayCountsCardioDoneAgainstWhatThePlanSetsThisWeek() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        val before = a.todayScreen()
        assertTrue(before.weekTarget > 0)  // lo que el plan pone de cardio esta semana, no la OMS
        assertEquals(0, before.weekDone)
        val cardio = (0 until 7).map { a.day(today.plusDays(-today.dayOfWeek.ordinal + it).toString()) }
            .first { d -> d.items.any { !it.isStrength } }
        a.markDone(cardio.date, cardio.items.first { !it.isStrength }.sport)
        val after = a.todayScreen()
        assertTrue(after.weekDone in 1..after.weekTarget, "hecho ${after.weekDone} de ${after.weekTarget}")
    }

    @Test
    fun healthScreeningSetsTheCeilingOrStopsThePlan() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.RACE, RaceInfo("Media", "running", "2027-03-14", distanceKm = 21.1))
        assertTrue(a.todayScreen().warnings.none { "intensidad" in it })  // sin respuestas, sin tope ni aviso (decisión 2026-10-21)
        val quality = setOf("vo2max", "threshold", "race_specific", "brick", "tempo", "anaerobic", "neuromuscular")
        // Activo con enfermedad conocida y sin síntomas: tope moderado, sin series en las próximas semanas
        a.saveProfile(profile.copy(screening = app.brivel.engine.Screening(active = true, knownDisease = true, symptoms = false)))
        val weeks = (0 until 4).map { w -> (0 until 7).map { a.day(today.plusDays(7 * w + it).toString()) } }.flatten()
        assertTrue(weeks.flatMap { it.items }.none { it.kind in quality })
        assertTrue(a.todayScreen().warnings.first().startsWith("Puedes seguir con intensidad moderada"))
        // Activo con síntomas: nada de ejercicio y a consultar
        a.saveProfile(profile.copy(screening = app.brivel.engine.Screening(active = true, knownDisease = false, symptoms = true)))
        assertTrue((0 until 7).all { a.day(today.plusDays(it).toString()).items.isEmpty() })
        assertTrue(a.todayScreen().warnings.first().startsWith("Deja de hacer ejercicio"))
        a.setGoal(GoalKind.FITNESS)
        assertTrue((0 until 7).all { a.day(today.plusDays(it).toString()).items.isEmpty() })
    }

    @Test
    fun preparatoryRacesGetTheirTaperRaceDayAndRecovery() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.RACE, RaceInfo("Maratón", "running", "2027-03-14", distanceKm = 42.2))
        assertFailsWith<IllegalArgumentException> { a.addRace(RaceInfo("Tarde", "running", "2027-04-01", "B")) }  // después de la principal
        assertFailsWith<IllegalArgumentException> { a.addRace(RaceInfo("Otra A", "running", "2027-01-10", "A")) }
        a.addRace(RaceInfo("Media de prueba", "running", "2027-01-10", "B", 21.1))  // domingo
        val race = a.day("2027-01-10")
        assertTrue(race.items.isEmpty())
        assertTrue(race.reasons.any { "Hoy es tu carrera: Media de prueba" in it.text })
        val quality = setOf("vo2max", "threshold", "race_specific", "brick", "tempo", "anaerobic", "neuromuscular", "long")
        (1..4).map { a.day(LocalDate(2027, 1, 10).plusDays(-it).toString()) }.forEach { d ->
            assertTrue(d.items.none { it.kind in quality }, "${d.date}: ${d.items.map { it.kind }}")
        }
        (1..3).map { a.day(LocalDate(2027, 1, 10).plusDays(it).toString()) }.forEach { d ->
            assertTrue(d.items.filter { !it.isStrength }.all { it.kind == "recovery" } && d.items.none { it.isStrength }, "${d.date}: ${d.items.map { it.kind }}")
        }
        a.removeRace("2027-01-10")
        assertTrue(a.day("2027-01-10").reasons.none { "Hoy es tu carrera" in it.text })
    }

    @Test
    fun aRestDayCanBecomeATrainingDay() {
        val a = app(MemoryStore())
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        val rest = (0 until 7).map { a.day(today.plusDays(it).toString()) }.firstOrNull { it.items.isEmpty() && a.canChangeDay(it.date) }
            ?: return
        assertTrue(a.minutesToTrain(rest) > 0)
        a.changeDay(rest.date, a.minutesToTrain(rest))
        assertTrue(a.day(rest.date).items.isNotEmpty(), "el día de descanso pasa a tener sesión")
        assertFalse(a.canChangeDay(today.plusDays(-1).toString()))
    }

    @Test
    fun dataSurvivesARestart() {
        val store = MemoryStore()
        app(store).apply { saveProfile(profile); setGoal(GoalKind.STRENGTH) }
        assertEquals(GoalKind.STRENGTH, app(store).data.goal?.kind)
    }

    @Test
    fun headlineAlwaysMatchesTheSessionOfTheDay() {
        // Punto 1 de la revisión: nunca "recuperación" arriba y otra sesión abajo
        for (kind in listOf(GoalKind.FITNESS, GoalKind.STRENGTH, GoalKind.RACE)) {
            for (offset in 0 until 21) {
                val date = today.plusDays(offset)
                val a = BrivelApp(MemoryStore(), MemoryStore(), { date })
                a.saveProfile(profile)
                a.setGoal(kind, if (kind == GoalKind.RACE) RaceInfo("Maratón", "running", "2027-02-14", distanceKm = 42.2) else null)
                val screen = a.todayScreen()
                val main = screen.day.items.firstOrNull { !it.isStrength }
                when {
                    screen.day.items.isEmpty() -> assertTrue(screen.headline.startsWith("Hoy descansas"), screen.headline)
                    main != null -> assertTrue(main.title.lowercase() in screen.headline, "${screen.headline} / ${main.title}")
                }
                // La tarjeta de estado y su color salen de la misma decisión
                when (screen.tone) {
                    Tone.REST -> assertTrue(screen.day.items.isEmpty())
                    Tone.CAUTION -> assertTrue(screen.day.adjustments.isNotEmpty() || "fatiga" in screen.stateTitle)
                    Tone.OK -> assertTrue(screen.day.adjustments.isEmpty() && screen.day.items.isNotEmpty())
                }
                assertEquals(7, screen.weekDots.size)
                assertEquals(1, screen.weekDots.count { it.isToday })
                assertEquals("L", screen.weekDots.first().letter)
            }
        }
    }

    @Test
    fun fatigueAdjustmentDrivesTheHeadline() {
        val store = MemoryStore()
        val a = app(store)
        a.saveProfile(profile)
        a.setGoal(GoalKind.RACE, RaceInfo("Maratón", "running", "2027-02-14", distanceKm = 42.2))
        // Muy cargado (frescura < −30): el motor pasa a recuperación y la frase lo dice
        val data = a.data.copy(cache = cache(ctl = 50.0, atl = 95.0), intervalsAthlete = "i1")
        store.write("brivel.data", Json.encodeToString(AppData.serializer(), data))
        val screen = app(store).todayScreen()
        if (screen.day.items.isNotEmpty()) {
            assertTrue(screen.headline.startsWith("Hoy toca bajar el ritmo"), screen.headline)
            assertEquals("recovery", screen.day.items.first { !it.isStrength }.kind)
            assertTrue(screen.headlineDetail.any { "Mucho cansancio para tu carga acumulada" in it.text })
        }
    }

    @Test
    fun chosenAlternativeBecomesTheMainSession() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        val dayWithAlt = (0 until 7).map { today.plusDays(-3 + it) }
            .map { a.day(it.toString()) }.first { d -> d.items.any { it.alternatives.isNotEmpty() } }
        val planned = dayWithAlt.items.first { it.alternatives.isNotEmpty() }
        val alt = planned.alternatives.first()
        a.chooseAlternative(dayWithAlt.date, planned.sport, alt.sport)
        val after = a.day(dayWithAlt.date).items.first { it.chosen }
        assertEquals(alt.sport, after.sport)
        assertEquals(planned.sport, after.slot)  // ocupa el sitio de la planificada en el calendario del reloj
        assertTrue(after.alternatives.any { it.sport == planned.sport })
    }

    @Test
    fun cannotMarkFutureSessionsAndChangesOnlyThisWeek() {
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        assertFailsWith<IllegalArgumentException> { a.markDone(today.plusDays(1).toString(), "running") }
        a.markDone(today.toString(), "running")
        assertTrue(a.data.manualDone.single().sport == "running")
        assertFailsWith<IllegalArgumentException> { a.changeDay(today.plusDays(7).toString(), 0) }
        a.changeDay(today.plusDays(1).toString(), 0)
        assertTrue(a.day(today.plusDays(1).toString()).items.isEmpty())
    }

    @Test
    fun `una sesion hecha ensena los datos de la actividad y no los planificados`() {
        val store = MemoryStore()
        val a = app(store)
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        val planned = a.day(today.toString()).items.first { !it.isStrength }
        // Más larga que la planificada, con distancia y pulso, y además marcada a mano
        val longer = buildJsonObject {
            put("id", "act-hoy"); put("type", if (planned.sport == "cycling") "Ride" else "Run")
            put("start_date_local", "${today}T08:00:00"); put("moving_time", (planned.durationMin + 20) * 60)
            put("distance", 15000); put("average_heartrate", 142)
        }
        val c = cache()
        store.write("brivel.data", Json.encodeToString(AppData.serializer(), a.data.copy(cache = c.copy(activities = c.activities + longer))))
        val b = app(store)
        b.markDone(today.toString(), planned.sport)
        for (item in listOf(b.day(today.toString()).items, b.todayScreen().day.items, b.month(2026, 10).weeks.flatten()
            .first { it.date == today.toString() }.planned).map { items -> items.first { it.slot == planned.slot } }) {
            assertEquals(planned.durationMin + 20, item.doneMin)
            assertTrue(item.doneDetail!!.startsWith("15,0 km · "), item.doneDetail)
            assertTrue(item.doneDetail!!.endsWith("142 ppm"), item.doneDetail)
        }
        // Lo que aún no se ha hecho sigue con lo planificado
        assertTrue(b.day(today.plusDays(2).toString()).items.all { it.doneMin == null && it.doneDetail == null })
    }

    @Test
    fun `la fuerza de la semana cuenta lo hecho, no lo planificado`() {
        assertEquals("Fuerza: 0 de 3 días (mínimo 2)", strengthLine(0, 3))
        assertEquals("Fuerza: 1 de 1 día (mínimo 2)", strengthLine(1, 1))
        assertEquals("Fuerza: 2 días hechos, mínimo cumplido", strengthLine(2, 3))
        val a = app()
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        assertTrue(a.todayScreen().strengthLine.startsWith("Fuerza: 0 de "))  // un jueves sin nada hecho
    }

    @Test
    fun monthShowsWhatYouDidWithAMeaningfulTitle() {
        val store = MemoryStore()
        val a = app(store)
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        store.write("brivel.data", Json.encodeToString(AppData.serializer(), a.data.copy(cache = cache())))
        val month = app(store).month(2026, 10)
        assertEquals("Octubre 2026", month.title)
        assertTrue(month.weeks.all { it.size == 7 })
        val yesterday = month.weeks.flatten().first { it.date == "2026-10-21" }
        assertEquals("Carrera · Tempo (Z3)", yesterday.done.single().title)
        assertTrue(month.weeks.flatten().filter { it.date > today.toString() }.all { it.done.isEmpty() })
    }

    @Test
    fun progressExplainsEachMetric() {
        val store = MemoryStore()
        val a = app(store)
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        assertFalse(a.progress().linked)
        store.write("brivel.data", Json.encodeToString(AppData.serializer(), a.data.copy(cache = cache())))
        val p = app(store).progress()
        val hrv = p.metrics.first { it.key == "hrv" }
        assertTrue("HRV" in hrv.explanation && hrv.normalLow != null && hrv.points.size > 30)
        assertNotNull(p.metrics.firstOrNull { it.key == "tsb" })
        assertTrue(p.weeklyMinutes.size == 12)
    }

    @Test
    fun todaysUnfinishedStepsAreNotTheLatest() {
        val days = (0..9).map { n -> buildJsonObject { put("id", today.plusDays(-n).toString()); put("steps", if (n == 0) 800 else 9000) } }
        val p = buildProgress(AppData(cache = IntervalsCache(JsonObject(emptyMap()), days, emptyList(), today.toString())), today)
        val steps = p.metrics.first { it.key == "steps" }
        assertEquals(9000.0, steps.latest)
        assertEquals("Pasos de ayer", steps.label)
        // Sin dato de ayer, el último es más antiguo: no se llama «de ayer»
        val old = buildProgress(AppData(cache = IntervalsCache(JsonObject(emptyMap()), days.drop(2), emptyList(), today.toString())), today)
        assertEquals("Pasos", old.metrics.first { it.key == "steps" }.label)
    }

    @Test
    fun linkSyncRenameSendAndForget() = runBlocking {
        val calls = mutableListOf<String>()
        val sent = mutableListOf<JsonObject>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            calls += "${request.method.value} $path"
            if (path == "/api/oauth/token") {
                val form = request.body.toByteArray().decodeToString()
                return@MockEngine if ("code=buena" in form && "code_verifier=" in form && "client_secret" !in form)
                    respond("""{"token_type":"Bearer","access_token":"tok","athlete":{"id":"i1","name":"Prueba"}}""",
                        HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                else respond("""{"error":"Invalid code_verifier"}""", HttpStatusCode.UnprocessableEntity)
            }
            if (request.headers[HttpHeaders.Authorization] != "Bearer tok") {
                return@MockEngine respond("no", HttpStatusCode.Unauthorized)
            }
            val body = when {
                request.method == HttpMethod.Post -> {
                    val events = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonArray
                    sent += events.map { it.jsonObject }
                    JsonArray(events.mapIndexed { n, e -> JsonObject(e.jsonObject + ("id" to JsonPrimitive(n))) }).toString()
                }
                request.method == HttpMethod.Put || request.method == HttpMethod.Delete -> "{}"
                path.endsWith("/wellness") -> cache().wellness.let { JsonArray(it) }.toString()
                path.endsWith("/activities") -> cache().activities.let { JsonArray(it) }.toString()
                else -> cache().athlete.toString()
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val secrets = MemoryStore()
        val a = app(secrets = secrets, engine = engine)
        a.saveProfile(profile)
        a.setGoal(GoalKind.FITNESS)
        fun state(url: String) = Url(url).parameters["state"]!!
        val start = a.startIntervals("brivel://intervals")
        assertEquals("S256", Url(start).parameters["code_challenge_method"])
        // Una vuelta con otro state no vale (y hay que volver a empezar)
        assertFailsWith<IllegalArgumentException> { a.finishIntervals("brivel://intervals?code=buena&state=otro") }
        assertFailsWith<IllegalStateException> { a.finishIntervals("brivel://intervals?code=buena&state=${state(start)}") }
        assertEquals(null, a.linkedAthlete)
        a.finishIntervals("brivel://intervals?code=buena&state=${state(a.startIntervals("brivel://intervals"))}")
        assertEquals("i1", a.linkedAthlete)
        assertEquals("tok", secrets.read("intervals.token"))
        assertNotNull(a.data.cache)
        assertTrue(calls.any { it == "PUT /api/v1/activity/act-1" })  // la de ayer, con su título de verdad
        assertTrue("act-1" in a.data.renamed)
        assertFalse("tok" in a.exportJson())  // el token nunca sale en la exportación

        val day = a.todayScreen().day
        if (day.items.isNotEmpty()) {
            val names = a.sendToday()
            assertEquals(day.items.size, names.size)
            assertTrue(sent.all { (it["external_id"] as JsonPrimitive).content.startsWith("brivel-${today}") })
        }
        a.disconnectIntervals()
        assertTrue(calls.any { it == "DELETE /api/v1/disconnect-app" })
        assertEquals(null, a.linkedAthlete)
        a.deleteAll()
        assertEquals(null, secrets.read("intervals.token"))
        assertTrue(a.needsOnboarding)
    }

    /** Condiciones de la API de intervals.icu desde el 2026-12-31: esperar tras un 429, desvincular sin permiso, solo OAuth. */
    @Test
    fun intervalsTermsRateLimitRevocationAndOAuthOnly() = runBlocking {
        var status = HttpStatusCode.TooManyRequests
        var calls = 0
        val engine = MockEngine { _ ->
            calls++
            respond("no", status, headersOf(HttpHeaders.RetryAfter, "120"))
        }
        fun linked(token: String?, key: String?): Pair<BrivelApp, MemoryStore> {
            val store = MemoryStore()
            val secrets = MemoryStore()
            store.write("brivel.data", Json.encodeToString(AppData.serializer(), AppData(intervalsAthlete = "i1", cache = cache())))
            token?.let { secrets.write("intervals.token", it) }
            key?.let { secrets.write("intervals.apiKey", it) }
            return app(store, secrets, engine) to secrets
        }
        // 429: no se vuelve a llamar hasta que pase lo que pidió
        val (a, _) = linked("tok", null)
        assertFailsWith<IllegalStateException> { a.sync() }
        val before = calls
        val wait = assertFailsWith<IllegalStateException> { a.sync() }
        assertTrue("esperar" in wait.message!!, wait.message)
        assertEquals(before, calls)
        assertNotNull(a.data.cache)
        // 401: retirado desde intervals.icu; se desvincula y se borra la copia
        status = HttpStatusCode.Unauthorized
        val (b, bSecrets) = linked("tok", null)
        assertFailsWith<IllegalStateException> { b.sync() }
        assertEquals(null, b.linkedAthlete)
        assertEquals(null, b.data.cache)
        assertEquals(null, bSecrets.read("intervals.token"))
        // Clave personal de antes de OAuth: ya no vale, se borra sin llamar a intervals.icu
        val (c, cSecrets) = linked(null, "clave")
        assertEquals(null, c.linkedAthlete)
        val n = calls
        c.sync()
        assertEquals(n, calls)
        assertEquals(null, cSecrets.read("intervals.apiKey"))
        assertEquals(null, c.data.cache)
    }

    /** Datos sintéticos de intervals.icu: 90 días de wellness y una carrera de tempo ayer. */
    private fun cache(ctl: Double = 55.0, atl: Double = 50.0): IntervalsCache {
        val athlete = buildJsonObject {
            put("icu_resting_hr", 48)
            put("sportSettings", buildJsonArray {
                add(buildJsonObject { put("types", buildJsonArray { add(JsonPrimitive("Run")) }); put("lthr", 172); put("max_hr", 190) })
                add(buildJsonObject { put("types", buildJsonArray { add(JsonPrimitive("Ride")) }); put("lthr", 165); put("max_hr", 188) })
            })
        }
        val wellness = (0 until 90).map { d ->
            buildJsonObject {
                put("id", today.plusDays(-d).toString())
                put("ctl", ctl); put("atl", atl)
                put("hrv", 55.0 + (d % 7)); put("restingHR", 48 + d % 3); put("sleepSecs", 25000 + 600 * (d % 5))
                put("sleepScore", 70 + d % 20)
            }
        }
        val activities = listOf(buildJsonObject {
            put("id", "act-1"); put("name", "Carrera matutina"); put("type", "Run")
            put("start_date_local", "2026-10-21T07:30:00"); put("moving_time", 3000)
            put("icu_training_load", 60)
            put("icu_hr_zone_times", buildJsonArray { listOf(300, 900, 1500, 300, 0, 0, 0).forEach { add(JsonPrimitive(it)) } })
        })
        return IntervalsCache(athlete, wellness, activities, today.toString())
    }

    @Test
    fun keysFromTheOldNameAreMoved() {
        val store = MemoryStore()
        store.write("trainsync.data", """{"schema":2,"reminderHour":7}""")
        val app = app(store)
        assertEquals(7, app.data.reminderHour)
        assertEquals(null, store.read("trainsync.data"))
        assertNotNull(store.read("brivel.data"))
    }

    @Test
    fun `si la politica cambio, la sincronizacion se para hasta aceptarla`() {
        val store = MemoryStore()
        val secrets = MemoryStore()
        secrets.write("sync.code", app.brivel.sync.SyncCode.generate().text)
        store.write("brivel.syncConsent", "2026-11-02 2026-11-02.2")  // aceptó una versión anterior
        // Sin red: si intentara sincronizar, fallaría
        val a = app(store, secrets, MockEngine { error("no debe salir a la red") })
        assertTrue(a.syncNeedsConsent)
        assertEquals(null, runBlocking { a.syncDevices() })
        a.acceptSyncPolicy()
        assertFalse(a.syncNeedsConsent)
        assertEquals("$today $PRIVACY_POLICY_VERSION", store.read("brivel.syncConsent"))
        a.forgetSync()
        assertFalse(a.syncNeedsConsent)  // sin sincronización no hay nada que aceptar
    }
}
