package app.brivel.app

import app.brivel.engine.plusDays
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/**
 * Lo que mandan Garmin, intervals.icu y el móvil, con valores imposibles: fechas que no existen, números enormes o negativos,
 * otro tipo del esperado. Puede rechazarse con un error en llano o entrar sin ese dato, pero nunca dejar guardado algo con lo
 * que una pantalla falle o se cuelgue: la app no volvería a abrir.
 */
class DatosDeFueraHostilesTest {
    private val today = LocalDate(2026, 11, 16)
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val bad = listOf(JsonNull, JsonPrimitive(""), JsonPrimitive("hola"), JsonPrimitive("2026-02-31"), JsonPrimitive("2026-11-10T99:99:99"),
        JsonPrimitive("0001-01-01"), JsonPrimitive("0001-01-01T00:00:00"), JsonPrimitive("9999-12-31T23:59:59"), JsonPrimitive(-1), JsonPrimitive(0),
        JsonPrimitive(1e300), JsonPrimitive(-1e300), JsonPrimitive(1e-300), JsonPrimitive(true), JsonArray(emptyList()), JsonObject(emptyMap()),
        JsonArray(listOf(JsonPrimitive(-5), JsonPrimitive(1e18))))

    /** Cambia valores al azar por otros imposibles: casi siempre del mismo tipo, que son los que pasan el lector de JSON. */
    private fun mutate(e: JsonElement, rnd: Random, rate: Double): JsonElement = when {
        rnd.nextDouble() < rate -> bad.filter { rnd.nextInt(50) == 0 || kind(it) == kind(e) }.ifEmpty { listOf(e) }.random(rnd)
        e is JsonObject -> JsonObject(e.mapValues { (_, v) -> mutate(v, rnd, rate) })
        e is JsonArray -> JsonArray(e.map { mutate(it, rnd, rate) })
        else -> e
    }

    private fun kind(e: JsonElement) = when { e is JsonPrimitive && e.isString -> "texto"; e is JsonPrimitive -> if (e.content == "true") "sí" else "número"; e is JsonArray -> "lista"; else -> "objeto" }

    private fun app(store: KeyValueStore, engine: MockEngine? = null, secrets: KeyValueStore = MemoryStore()) = BrivelApp(store, secrets, { today }, engine)

    private fun ready(store: KeyValueStore) = app(store).apply {
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running", "cycling"),
            days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        setGoal(GoalKind.FITNESS)
    }

    /** Todas las pantallas, con la app recién abierta de lo guardado. */
    private fun open(store: KeyValueStore, what: String) {
        val took = measureTime {
            try {
                val a = app(store)
                a.todayScreen(); a.todayWidgets(); a.progress(); a.progressTiles(); a.month(2026, 11); a.month(2026, 10)
                a.calendarWeek(today.toString()); a.planOverview(); a.zoneBounds(null); a.watchWorkoutsOrNull()
                a.day(today.toString()); a.reminderText(today.toString()); a.exportJson()
            } catch (e: Exception) {
                fail("$what: ${e::class.simpleName}: ${e.message}\n${e.stackTrace.take(6).joinToString("\n")}")
            }
        }
        assertTrue(took < 10.seconds, "$what: $took")
    }

    private fun BrivelApp.watchWorkoutsOrNull() = try { watchWorkouts() } catch (_: IllegalStateException) { null }

    private val days = (0..40).map { d -> DailyHealth(today.plusDays(-d).toString(), 420.0, 55.0, 52.0, 72.0, 9000.0, 48.0, 80.0, 90.0, 97.0, 14.0, 18.0, 30.0) }
    private val workouts = (1..20).map { d -> Workout("garmin-$d", listOf("running", "cycling", "strength")[d % 3], "${today.plusDays(-d)}T07:00:00", 50.0,
        145.0, 172.0, listOf(300.0, 1200.0, 900.0, 300.0, 200.0, 100.0, 0.0), 9000.0, "fenix 8") }

    @Test fun garminDeliveriesNeverBreakTheApp() {
        val good = json.encodeToString(GarminDelivery(1, days, workouts))
        for (seed in 1..300) {
            val store = MemoryStore()
            val a = ready(store)
            val sent = mutate(json.parseToJsonElement(good), Random(seed), listOf(0.002, 0.02, 0.2).random(Random(seed)))
            try { a.importGarmin(sent.toString()) } catch (_: IllegalArgumentException) { }
            open(store, "Garmin, semilla $seed")
        }
    }

    @Test fun phoneHealthNeverBreaksTheApp() {
        val good = json.encodeToString(HealthSnapshot("Apple Salud", days, workouts, today.toString()))
        var read = 0
        for (seed in 1..200) {
            val sent = mutate(json.parseToJsonElement(good), Random(seed), listOf(0.002, 0.01).random(Random(seed)))
            val snapshot = runCatching { json.decodeFromString<HealthSnapshot>(sent.toString()) }.getOrNull() ?: continue
            read++
            val store = MemoryStore()
            ready(store).importHealth(snapshot)
            open(store, "Salud, semilla $seed")
        }
        assertTrue(read > 100, "solo $read de 200 pasaron el lector: la prueba no prueba nada")
    }

    @Test fun intervalsAnswersNeverBreakTheApp() = runTest {
        val athlete = """{"id":"i1","name":"A","icu_resting_hr":50,"sportSettings":[{"types":["Run"],"lthr":165,"max_hr":188,"threshold_pace":3.8,"ftp":250}]}"""
        val wellness = days.joinToString(",", "[", "]") { """{"id":"${it.date}","ctl":40.5,"atl":45.1,"sleepSecs":25000,"hrv":55,"restingHR":51,"weight":72,"steps":9000,"vo2max":48}""" }
        val activities = workouts.joinToString(",", "[", "]") { """{"id":"${it.id}","type":"Run","start_date_local":"${it.start}","moving_time":3000,"distance":9000,"average_heartrate":145,"max_heartrate":172,"icu_training_load":50,"icu_hr_zone_times":[300,1200,900,300,200,100,0],"name":"x"}""" }
        for (seed in 1..200) {
            val rnd = Random(seed)
            val engine = MockEngine { r ->
                val body = when { "wellness" in r.url.encodedPath -> wellness; "activities" in r.url.encodedPath -> activities; else -> athlete }
                respond(mutate(json.parseToJsonElement(body), rnd, listOf(0.001, 0.01, 0.1).random(rnd)).toString(), HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"))
            }
            val store = MemoryStore()
            ready(store)
            store.write("brivel.data", json.encodeToString(json.decodeFromString<AppData>(store.read("brivel.data")!!).copy(intervalsAthlete = "i1")))
            val a = app(store, engine, MemoryStore().apply { write("intervals.token", "tok") })
            try { a.sync() } catch (_: IllegalArgumentException) { } catch (_: IllegalStateException) { }
            open(store, "intervals.icu, semilla $seed")
        }
    }

    @Test fun whatIsPlausibleStays() {
        val store = MemoryStore()
        val a = ready(store)
        a.importGarmin(json.encodeToString(GarminDelivery(1, days, workouts)))
        assertEquals(days.sortedBy { it.date }, a.data.garmin!!.days)
        assertEquals(workouts.sortedBy { it.start }, a.data.garmin!!.workouts)
    }
}
