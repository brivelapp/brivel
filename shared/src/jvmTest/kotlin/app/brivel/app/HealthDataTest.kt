package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HealthDataTest {
    @Test
    fun `la misma noche apuntada por el móvil y el reloj cuenta una vez`() {
        val h = 3600L
        // Móvil 23–07 y reloj 23:30–07:30 se solapan: 8 h 30 min, no 16 h
        assertEquals(510.0, coveredMinutes(listOf(SleepSpan(0, 8 * h), SleepSpan(h / 2, 8 * h + h / 2))))
        // Un tramo dentro de otro no suma; uno separado (siesta) sí
        assertEquals(500.0, coveredMinutes(listOf(SleepSpan(0, 8 * h), SleepSpan(h, 2 * h), SleepSpan(10 * h, 10 * h + 1200))))
        // Tramos vacíos o al revés no cuentan
        assertEquals(0.0, coveredMinutes(listOf(SleepSpan(5, 5), SleepSpan(10, 0))))
        assertEquals(0.0, coveredMinutes(emptyList()))
    }

    private val today = LocalDate(2026, 10, 22)
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running", "walking"), days = mapOf("MON" to 60, "WED" to 60, "FRI" to 60, "SAT" to 90))

    private fun snapshot() = HealthSnapshot("Health Connect",
        days = (0 until 60).map { d ->
            DailyHealth(today.plusDays(-d).toString(), sleepMinutes = 420.0 + d % 30, hrv = 50.0 + d % 9,
                restingHr = 52.0 + d % 4, weightKg = 72.0, steps = 8000.0 + 100 * (d % 10))
        },
        workouts = (1 until 40 step 2).map { d ->
            Workout("w$d", if (d % 4 == 1) "running" else "walking", "${today.plusDays(-d)}T07:30:00", 45.0,
                avgHr = if (d % 4 == 1) 150.0 else null, maxHr = 178.0,
                zoneSeconds = listOf(300.0, 1500.0, 600.0, 300.0, 0.0, 0.0, 0.0))
        },
        syncedAt = today.toString())

    @Test
    fun theAppWorksWithPhoneDataOnly() {
        val store = MemoryStore()
        val app = BrivelApp(store, MemoryStore(), { today })
        app.saveProfile(profile)
        app.setGoal(GoalKind.FITNESS)
        assertTrue(app.todayScreen().askReadiness || app.todayScreen().day.items.isEmpty())
        app.importHealth(snapshot())
        val progress = app.progress()
        assertTrue(progress.linked)
        assertTrue(listOf("sleep", "hrv", "restingHR", "weight", "steps", "ctl", "tsb").all { k -> progress.metrics.any { it.key == k } })
        assertTrue(progress.weeklyMinutes.any { it.value > 0 })
        assertFalse(app.todayScreen().askReadiness)  // con datos del reloj no hacen falta las preguntas
        app.todayScreen().let { t ->  // «ajustado» solo si algo lo ajustó (UX-R01-002, R3a P1)
            assertEquals(when { t.day.items.isEmpty() -> "Hoy no hay sesión que ajustar."
                t.day.adjustments.isEmpty() -> "Con los datos de tu reloj, la sesión queda como estaba."
                else -> "" }, t.readinessNote)
        }
        assertFalse(app.todayScreen().linked)  // pero enviar al reloj sigue necesitando intervals.icu
        val month = app.month(2026, 10)
        assertTrue(month.weeks.flatten().any { d -> d.done.any { it.title.startsWith("Carrera ·") } })
        // Sobrevive a un reinicio y la versión del formato queda guardada
        assertEquals("Health Connect", BrivelApp(store, MemoryStore(), { today }).data.health?.source)
        assertEquals(SCHEMA, BrivelApp(store, MemoryStore(), { today }).data.schema)
    }

    @Test
    fun loadComesFromHeartRateOrDuration() {
        val cache = healthCache(snapshot(), profile, today)
        val withHr = cache.activities.first { it["id"].toString() == "\"w1\"" }
        val noHr = cache.activities.first { it["id"].toString() == "\"w3\"" }
        assertEquals("18.75", noHr["icu_training_load"].toString())  // 45 min caminando sin pulso → 25/h
        assertTrue(withHr["icu_training_load"].toString().toDouble() > 18.75)
        assertTrue(cache.wellness.last()["ctl"].toString().toDouble() > 0)
        assertEquals(today.toString(), cache.wellness.last()["id"].toString().trim('"'))
    }

    @Test
    fun watchDataAdjustsTodayWithoutAskingForHealthGoals() {
        val thursday = profile.copy(days = profile.days + ("THU" to 60))  // hoy (jueves) toca entrenar
        fun todayWith(hrv: (Int) -> Double): TodayScreen {
            val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
            app.saveProfile(thursday)
            app.setGoal(GoalKind.FITNESS)
            val s = snapshot()
            app.importHealth(s.copy(days = s.days.mapIndexed { d, day -> day.copy(hrv = hrv(d)) }))
            return app.todayScreen()
        }
        val calm = todayWith { d -> 60.0 + d % 5 }
        assertTrue(calm.day.items.isNotEmpty())
        assertTrue(calm.day.adjustments.isEmpty())  // sin falsas alarmas
        val tired = todayWith { d -> if (d < 7) 35.0 else 60.0 + d % 5 }  // VFC hundida la última semana
        assertTrue(tired.day.adjustments.any { "variabilidad del pulso" in it.text }, tired.day.adjustments.toString())
        assertFalse(tired.askReadiness)
        assertTrue(tired.day.items.sumOf { it.durationMin } <= calm.day.items.sumOf { it.durationMin })
    }

    @Test
    fun shortNightAgainstYourUsualSleepAdjustsToday() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(profile.copy(days = profile.days + ("THU" to 60)))
        app.setGoal(GoalKind.FITNESS)
        val s = snapshot()
        app.importHealth(s.copy(days = s.days.map { if (it.date == today.toString()) it.copy(sleepMinutes = 290.0) else it }))
        assertTrue(app.todayScreen().day.adjustments.any { "Has dormido 4.8 h" in it.text }, app.todayScreen().day.adjustments.toString())
    }

    @Test
    fun thresholdComesFromYourHardestSessions() {
        val s = snapshot()
        assertEquals(null, healthCache(s, profile, today).athlete["sportSettings"]?.let { (it as kotlinx.serialization.json.JsonArray).firstOrNull() })
        // Un 10 km de 42 min a 168 de media con FC máx. medida de 186: esa media es tu umbral
        val hard = s.copy(workouts = s.workouts + Workout("race", "running", "${today.plusDays(-5)}T09:00:00", 42.0, avgHr = 168.0, maxHr = 186.0))
        assertEquals(168.0, estimatedLthr(hard.workouts, "running", 186.0))
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(profile)
        app.setGoal(GoalKind.FITNESS)
        app.importHealth(hard)
        assertEquals(168.0, Planner(app.data, today).physiology?.lthrFor("running"))
        assertEquals(186.0, Planner(app.data, today).physiology?.maxHr)
        // Un rodaje suave no sirve: queda por debajo del 85 % de la FC máx.
        assertEquals(null, estimatedLthr(listOf(Workout("easy", "running", "${today}T07:00:00", 45.0, avgHr = 140.0)), "running", 186.0))
        assertEquals(0.95 * 186, estimatedLthr(listOf(Workout("x", "running", "${today}T07:00:00", 30.0, avgHr = 184.0)), "running", 186.0))
    }

    @Test
    fun withoutSleepOrHrvTheQuestionsStay() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(profile.copy(days = profile.days + ("THU" to 60)))
        app.setGoal(GoalKind.FITNESS)
        val s = snapshot()
        app.importHealth(s.copy(days = s.days.map { it.copy(sleepMinutes = null, hrv = null) }))  // solo pasos y peso
        assertTrue(app.todayScreen().askReadiness)
        assertEquals(READINESS_ASK, app.todayScreen().readinessNote)  // dice para qué sirven (UX-R03A-012)
        app.answerReadiness(2, 2, 3)
        assertFalse(app.todayScreen().askReadiness)
        // Lo respondido, sobre cuánto, y sin «ajustado»: lo dice el motivo del ajuste (R3a P1, UX-R03A-012)
        assertEquals("Tus respuestas, de 1 (mal) a 5 (bien): sueño 2, energía 2 y agujetas 3.", app.todayScreen().readinessNote)
        assertEquals(Readiness(2, 2, 3), app.todayScreen().readinessAnswers)
        assertTrue(app.todayScreen().day.adjustments.isNotEmpty())
    }

    @Test
    fun progressShowsStatusPredictionsAndRecentWorkouts() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(profile)
        app.setGoal(GoalKind.FITNESS)
        val s = snapshot()
        app.importHealth(s.copy(days = s.days.map { it.copy(vo2max = 50.0) }))
        val p = app.progress()
        kotlin.test.assertNotNull(p.status)
        assertEquals(listOf("5 km", "10 km", "Media maratón", "Maratón"), p.predictions.map { it.distance })
        assertTrue(p.predictions.first().time.startsWith("19:5"), p.predictions.first().time)  // VDOT 50: 19:57 (Daniels)
        assertTrue(p.predictionSource!!.startsWith("tu capacidad aeróbica (50)"))
        assertEquals(10, p.recent.size)
        assertTrue(p.recent.zipWithNext().all { (a, b) -> a.date >= b.date })
        assertTrue(p.weeklyMinutes.takeLast(4).all { it.value > 0 })  // los paseos sin pulso también cuentan
        // Sin VO2max ni carreras con distancia, no se inventa una previsión
        app.importHealth(s)
        assertTrue(app.progress().predictions.isEmpty())
        // Con la distancia de una carrera del móvil (5 km en 22 min), la previsión sale de ella
        app.importHealth(s.copy(workouts = s.workouts + Workout("run5k", "running", "${today.plusDays(-3)}T08:00:00", 22.0,
            avgHr = 165.0, distanceMeters = 5000.0)))
        val p2 = app.progress()
        assertEquals("22:00", p2.predictions.first().time)
        assertTrue(p2.predictionSource!!.startsWith("tu mejor carrera"))
        val run = p2.recent.first { it.date == today.plusDays(-3).toString() && it.minutes == 22 }
        assertEquals("5,0 km · 4:24 /km · 165 ppm · carga ${run.load}", run.detail)
        assertEquals(listOf("21,0 km · 25,2 km/h"), listOf(activityDetail("cycling", 21000.0, 3000.0, null, null)))
    }

    @Test
    fun anEmptyReadDoesNotWipeYourData() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.importHealth(snapshot())
        app.importHealth(HealthSnapshot("Health Connect", emptyList(), emptyList(), today.toString()))  // sin permiso
        assertEquals(60, app.data.health?.days?.size)
        app.clearHealth()
        kotlin.test.assertNull(app.data.health)
    }

    @Test
    fun oldDataIsMigrated() {
        val old = AppData(schema = 1, profile = profile)
        assertEquals(SCHEMA, migrate(old).schema)
        assertEquals(profile, migrate(old).profile)
    }

    @Test
    fun garminAddsUpAndWinsOverThePhone() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.importGarmin("""{"v":1,"days":[{"date":"2026-10-21","restingHr":51.0,"steps":8000.0}],"workouts":[]}""")
        // Otro envío del mismo día con otro dato no borra el primero; uno corregido sustituye
        app.importGarmin("""{"v":1,"days":[{"date":"2026-10-21","hrv":44.0},{"date":"2026-10-22","steps":120.0}],
            "workouts":[{"id":"garmin-1","sport":"running","start":"2026-10-21T08:00:00","minutes":50.0,"avgHr":148.0,"device":"Forerunner 965"}]}""")
        app.importGarmin("""{"v":1,"days":[{"date":"2026-10-21","steps":9000.0}]}""")
        val garmin = app.data.garmin!!
        assertEquals(DailyHealth("2026-10-21", hrv = 44.0, restingHr = 51.0, steps = 9000.0), garmin.days.first())
        assertEquals("Forerunner 965", garmin.workouts.single().device)
        assertEquals("2026-10-22", app.garminSyncedAt())
        assertFails { app.importGarmin("""{"v":2}""") }

        // Con el móvil: el día de Garmin manda y el móvil rellena; su copia de la misma carrera no cuenta dos veces
        val phone = HealthSnapshot("Apple Salud", listOf(DailyHealth("2026-10-21", sleepMinutes = 420.0, restingHr = 55.0)),
            listOf(Workout("hk-1", "running", "2026-10-21T08:03:00", 49.0), Workout("hk-2", "walking", "2026-10-21T18:00:00", 30.0)),
            "2026-10-22T07:00")
        val both = combinedHealth(phone, garmin)!!
        assertEquals(DailyHealth("2026-10-21", sleepMinutes = 420.0, hrv = 44.0, restingHr = 51.0, steps = 9000.0), both.days.first())
        assertEquals(listOf("garmin-1", "hk-2"), both.workouts.map { it.id })
        assertEquals("Apple Salud y Garmin", both.source)
        assertTrue(app.data.deviceData(today) != null)

        // Atribución (Garmin API Brand Guidelines): bajo cada dato suyo y en lo calculado con ellos
        val progress = buildProgress(app.data, today)
        assertEquals("Garmin", progress.metrics.first { it.key == "hrv" }.source)
        assertEquals("Garmin Forerunner 965", progress.recent.single().source)
        assertEquals(GARMIN_DERIVED, progress.garminNote)
        assertEquals(GARMIN_DERIVED, buildToday(app.data, today).garminNote)
        assertEquals("Garmin Forerunner 965", buildMonth(app.data, today, 2026, 10).weeks.flatten()
            .first { it.date == "2026-10-21" }.done.single().source)
        assertEquals("Garmin fenix 8", garminSource("Garmin fenix 8"))
        // El móvil aporta el pulso en reposo de un día que Garmin no tiene: las dos fuentes
        val mixed = phone.copy(days = phone.days + DailyHealth("2026-10-20", restingHr = 54.0))
        assertEquals("Garmin y Apple Salud", buildProgress(app.data.copy(health = mixed), today).metrics.first { it.key == "restingHR" }.source)
        assertEquals(null, buildProgress(app.data.copy(garmin = null, health = phone), today).metrics.first().source)
        app.clearGarmin()
        assertEquals(null, app.data.garmin)
    }

    @Test fun calendarTitleFromHeartRateWithoutZones() {
        fun title(sport: String, minutes: Double, avgHr: Double?): String {
            val s = HealthSnapshot("Health Connect", emptyList(), listOf(Workout("t", sport, "${today}T07:30:00", minutes, avgHr = avgHr),
                Workout("race", "running", "${today.plusDays(-5)}T09:00:00", 40.0, avgHr = 170.0, maxHr = 186.0)), "${today}T08:00:00")
            return buildMonth(AppData(health = s), today, today.year, today.month.number).weeks.flatten().first { it.date == today.toString() }.done.single().title
        }
        assertEquals("${SPORT_LABEL["running"]} · Rodaje suave", title("running", 45.0, 130.0))
        assertEquals("${SPORT_LABEL["running"]} · Tirada larga", title("running", 100.0, 130.0))
        assertEquals("${SPORT_LABEL["running"]} · Ritmo medio", title("running", 45.0, 150.0))
        assertEquals("${SPORT_LABEL["running"]} · Ritmo alto", title("running", 45.0, 168.0))
        assertEquals(SPORT_LABEL["running"], title("running", 45.0, null))  // sin pulso, solo el deporte
    }
}
