package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Lo calculado se reutiliza mientras no cambien los datos ni el día (UX-R10W-001: cada pintado pedía la pantalla otra
 * vez) y se recalcula tras cada cambio, con el mismo resultado que sin guardar nada.
 */
class CachedTest {
    private var today = LocalDate(2026, 10, 22)  // jueves
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running", "cycling"), days = mapOf("MON" to 60, "TUE" to 60, "THU" to 75, "SAT" to 90, "SUN" to 60))

    private fun app(store: KeyValueStore = MemoryStore()) = BrivelApp(store, MemoryStore(), { today }).apply {
        if (needsOnboarding) { saveProfile(profile); setGoal(GoalKind.FITNESS) }
    }

    private fun watch() = HealthSnapshot("Health Connect",
        days = (0 until 60).map { d -> DailyHealth(today.plusDays(-d).toString(), sleepMinutes = 420.0 + d % 30, hrv = 50.0 + d % 9, restingHr = 52.0) },
        workouts = (1 until 40 step 2).map { d -> Workout("w$d", "running", "${today.plusDays(-d)}T07:30:00", 45.0, avgHr = 150.0, maxHr = 178.0) },
        syncedAt = today.toString())

    /** Todas las pantallas que se guardan, para comparar una a una. */
    private fun BrivelApp.screens(): List<Any?> = listOf(todayScreen(), todayWidgets(), progress(), progressTiles(),
        month(2026, 10), planOverview(), day("2026-10-24"), strengthScreen(lastStrengthDate() ?: "2026-10-20"), activities(), gear())

    @Test
    fun sinCambiosNoSeRecalculaYTrasUnCambioSi() {
        val store = MemoryStore()
        val a = app(store)
        val first = a.screens()
        a.screens().zip(first).forEach { (again, before) -> assertSame(before, again) }  // sin cambios: los mismos objetos

        val date = a.todayScreen().day.items.first().let { today.toString() to it.sport }
        a.markDone(date.first, date.second)
        val changed = a.screens()
        assertNotSame(first[0], changed[0])
        assertTrue(a.todayScreen().day.doneSports.isNotEmpty())  // ya sale hecha
        assertEquals(app(store).screens(), changed)  // lo mismo que calcula una app recién abierta, sin nada guardado
    }

    @Test
    fun cambiaElDiaYSeRecalcula() {
        val a = app()
        val thursday = a.todayScreen()
        today = today.plusDays(1)
        val friday = a.todayScreen()
        assertNotSame(thursday, friday)
        assertNotEquals(thursday.dateLabel, friday.dateLabel)
    }

    @Test
    fun losWidgetsDeEsteDispositivoTambienCuentan() {
        val a = app()
        val before = a.todayWidgets()
        a.addWidget("sleep", wide = false)  // no está en AppData: va en la clave de lo guardado
        assertTrue(a.todayWidgets().any { it.key == "sleep" } && before.none { it.key == "sleep" })
        val tiles = a.progressTiles()
        a.setProgressTiles(PROGRESS_TILES.map { it.first }.reversed().take(TILE_COUNT))
        assertNotEquals(tiles.map { it.key }, a.progressTiles().map { it.key })
    }

    @Test
    fun losDatosDelRelojSeVuelvenACalcularAlCambiar() {
        val store = MemoryStore()
        val a = app(store)
        assertTrue(a.progress().metrics.isEmpty())
        a.importHealth(watch())
        assertTrue(a.progress().metrics.any { it.key == "sleep" })  // deviceData no se queda con lo de antes
        a.saveProfile(profile.copy(birthYear = 1960))  // otra FC máxima: otras zonas y otra carga
        assertEquals(app(store).screens(), a.screens())
    }
}
