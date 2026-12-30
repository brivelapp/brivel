package app.brivel.sync

import app.brivel.app.BrivelApp
import app.brivel.app.KeyValueStore
import app.brivel.app.ManualDone
import app.brivel.app.RESCUE_KEY
import app.brivel.app.SCHEMA
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Los datos no se pierden aunque lo guardado no se pueda leer (2026-12-30): antes, la app arrancaba vacía, el primer
 * cambio machacaba lo guardado y, con la sincronización activa, borraba también la copia y los demás dispositivos.
 */
class DataSafetyTest {
    private class Store(val map: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        override fun read(key: String) = map[key]
        override fun write(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }
    private val today = LocalDate(2026, 11, 2)
    private fun app(store: Store) = BrivelApp(store, Store(), { today })
    private val run = ManualDone("2026-11-02", "running")
    private val swim = ManualDone("2026-11-01", "swimming_pool")

    private fun saved(): Store = Store().also { s -> app(s).run { markDone(run.date, run.sport); markDone(swim.date, swim.sport) } }

    @Test
    fun cutDataIsKeptAndTheAppOpens() {
        val store = saved()
        val cut = store.map["brivel.data"]!!.dropLast(40)  // se cortó al escribir
        store.map["brivel.data"] = cut
        val app = app(store)
        assertEquals(cut, store.map[RESCUE_KEY])
        assertNotNull(app.rescueText)
        app.markDone("2026-10-30", "running")
        assertEquals(cut, app(store).rescueJson())  // el primer cambio ya no lo machaca
        app.forgetRescue()
        assertNull(app.rescueText)
        assertNull(app(store).rescueText)
    }

    @Test
    fun oneBrokenRowDoesNotLoseTheRest() {
        val store = saved()
        val broken = store.map["brivel.data"]!!.replace("\"manualDone\":[", "\"manualDone\":[{\"date\":7},")
            .replace("\"readiness\":{", "\"readiness\":{\"2026-11-01\":{\"sleep\":\"mal\"},\"2026-11-02\":{\"sleep\":3,\"energy\":3,\"soreness\":3}")
        store.map["brivel.data"] = broken
        val app = app(store)
        assertEquals(listOf(run, swim), app.data.manualDone)
        assertEquals(setOf("2026-11-02"), app.data.readiness.keys)
        assertNotNull(app.rescueText)
        assertEquals(broken, app.rescueJson())
    }

    @Test
    fun dataFromANewerVersionIsNotRewrittenByAnOldOne() {
        val store = saved()
        val newer = store.map["brivel.data"]!!.replace("\"schema\":$SCHEMA", "\"schema\":${SCHEMA + 1},\"campoNuevo\":[1,2]")
        store.map["brivel.data"] = newer
        val app = app(store)
        app.markDone("2026-10-30", "running")
        assertEquals(newer, app.rescueJson())
        assertTrue(app.data.manualDone.containsAll(listOf(run, swim)))
    }

    @Test
    fun discardedRescueDoesNotComeBack() {
        val store = saved()
        store.map["brivel.data"] = store.map["brivel.data"]!!.dropLast(40)
        app(store).forgetRescue()
        assertNull(app(store).rescueText)
    }

    /** «Borrar mis datos» (RGPD, art. 17): después no queda nada en el dispositivo, tampoco una clave nueva que se olvide. */
    @Test
    fun deletingEverythingLeavesNothingBehind() = runTest {
        val store = saved()
        val secrets = Store()
        store.map["brivel.data"] = store.map["brivel.data"]!!.dropLast(40)
        val app = BrivelApp(store, secrets, { today }, MockEngine { r ->
            if (r.method == HttpMethod.Get) respond("""{"error":"No hay copia"}""", HttpStatusCode.NotFound)
            else respond("""{"url":"https://connect.garmin.com/","state":"st"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"1\""))
        })
        app.setGarminLink("a", "b", "buzon")
        app.markDone(run.date, run.sport)
        app.removeWidget(app.widgetSlots.first().key)
        app.setProgressTiles(app.progressTileKeys.reversed())
        app.closeConnectInvite()
        app.startWorkout(null)
        app.addWorkoutExercise("Sentadilla con barra")
        app.beginTraining(today.toString())
        app.setDone(today.toString(), "Sentadilla con barra", 1, 60.0, 8, null)
        app.saveRoutineDraft(app.routineToEdit("").copy(name = "Pierna"))
        app.startRecording("running", 1_793_260_800L)
        app.startIntervals("brivel://intervals")
        app.startGarmin()
        app.createSync()
        assertTrue(store.map.size > 8 && secrets.map.size > 3, "la prueba tiene que haber usado de todo: ${store.map.keys} ${secrets.map.keys}")
        app.deleteAll()
        assertEquals(emptyMap(), store.map.filterValues { it.isNotEmpty() })
        assertEquals(emptyMap(), secrets.map.toMap())
    }

    @Test
    fun goodDataLeavesNoRescue() {
        val store = saved()
        assertNull(app(store).rescueText)
        assertNull(app(store).rescueJson())
        assertNull(app(Store()).rescueText)
    }

    @Test
    fun aDeviceWithBrokenDataDoesNotEraseTheServerNorTheOthers() = runTest {
        var copy: Pair<Long, ByteArray>? = null
        val engine = MockEngine { r ->
            when (r.method) {
                HttpMethod.Get -> copy?.let { respond(it.second, HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"${it.first}\"")) }
                    ?: respond("""{"error":"No hay copia"}""", HttpStatusCode.NotFound)
                else -> {
                    val v = (copy?.first ?: 0) + 1
                    copy = v to r.body.toByteArray()
                    respond("", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"$v\""))
                }
            }
        }
        val keys = deriveKeys(SyncCode.fromSecret(ByteArray(16) { it.toByte() }))
        fun syncer(app: BrivelApp, store: Store) = Syncer(app, store, keys, SyncClient("https://brivel.app/api/boveda", keys.bearer, engine))
        val phone = saved()
        syncer(app(phone), phone).sync(create = true)
        val tablet = Store()
        syncer(app(tablet), tablet).sync()

        phone.map["brivel.data"] = "{\"schema\":"  // ilegible
        val again = app(phone)
        syncer(again, phone).sync()
        assertEquals(setOf(run, swim), again.data.manualDone.toSet(), "el móvil recupera lo suyo del servidor")
        val other = app(tablet)
        syncer(other, tablet).sync()
        assertEquals(setOf(run, swim), other.data.manualDone.toSet(), "la tableta no pierde nada")
    }
}
