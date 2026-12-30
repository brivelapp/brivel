package app.brivel.sync

import app.brivel.app.AppData
import app.brivel.app.IntervalsCache
import app.brivel.app.KeyValueStore
import app.brivel.app.ManualDone
import app.brivel.app.BrivelApp
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Servidor falso con las mismas reglas que server/src/index.ts (versiones, 404 y 409). */
private class FakeServer {
    val copies = mutableMapOf<String, Pair<Long, ByteArray>>()  // token → versión y bloque
    var beforeNextPut: (suspend () -> Unit)? = null  // otro dispositivo que sube justo antes
    var puts = 0

    val engine = MockEngine { request ->
        val id = request.headers[HttpHeaders.Authorization]!!.removePrefix("Bearer ")
        val current = copies[id]
        when (request.method) {
            HttpMethod.Get -> current?.let { respond(it.second, HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"${it.first}\"")) }
                ?: respond("""{"error":"No hay copia"}""", HttpStatusCode.NotFound)
            HttpMethod.Delete -> respond("", HttpStatusCode.NoContent).also { copies.remove(id) }
            else -> {
                puts++
                beforeNextPut?.also { beforeNextPut = null }?.invoke()
                val now = copies[id]
                val body = request.body.toByteArray()
                val version = when {
                    request.headers[HttpHeaders.IfNoneMatch] == "*" -> if (now == null) 1L else null
                    else -> request.headers[HttpHeaders.IfMatch]!!.trim('"').toLong().takeIf { it == now?.first }?.plus(1)
                }
                if (version == null) respond("""{"error":"Otro subió antes"}""", HttpStatusCode.Conflict)
                else respond("", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"$version\"")).also { copies[id] = version to body }
            }
        }
    }
}

private class Store : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun read(key: String) = map[key]
    override fun write(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

/** Un dispositivo: sus datos, su almacén y su Syncer contra el servidor falso. */
private class Device(server: FakeServer, val keys: SyncKeys) {
    val store = Store()
    val app = BrivelApp(store, Store(), { LocalDate(2026, 11, 2) })
    val syncer = Syncer(app, store, keys, SyncClient("https://brivel.app/api/boveda", keys.bearer, server.engine))
    val done get() = app.data.manualDone.toSet()

    fun mark(date: String, sport: String) = app.markDone(date, sport)
}

class SyncerTest {
    private val server = FakeServer()
    private val run = ManualDone("2026-11-02", "running")
    private val ride = ManualDone("2026-11-01", "cycling")
    private val swim = ManualDone("2026-10-31", "swimming_pool")

    private suspend fun pair(): Pair<Device, Device> {
        val keys = deriveKeys(SyncCode.generate())
        return Device(server, keys) to Device(server, keys)
    }

    @Test
    fun firstDeviceCreatesSecondJoinsAndBothEndEqual() = runTest {
        val (a, b) = pair()
        a.mark(run.date, run.sport)
        b.mark(ride.date, ride.sport)
        assertEquals(1, a.syncer.sync(create = true).version)
        assertEquals(2, b.syncer.sync().version)  // b junta lo suyo con la copia y sube la 2
        a.syncer.sync()
        assertEquals(setOf(run, ride), a.done)
        assertEquals(setOf(run, ride), b.done)
        val putsBefore = server.puts
        a.syncer.sync()  // sin cambios: no sube nada
        assertEquals(putsBefore, server.puts)
    }

    @Test
    fun deletionsTravel() = runTest {
        val (a, b) = pair()
        a.mark(run.date, run.sport)
        a.mark(ride.date, ride.sport)
        a.syncer.sync(create = true)
        b.syncer.sync()
        b.app.unmarkDone(run.date, run.sport)
        b.syncer.sync()
        a.syncer.sync()
        assertEquals(setOf(ride), a.done)
    }

    @Test
    fun undoTravelsAndKeepsWhatTheOtherDeviceDid() = runTest {
        val (a, b) = pair()
        a.syncer.sync(create = true)
        b.syncer.sync()
        a.app.forgetUndo()
        a.mark(run.date, run.sport)
        a.syncer.sync()  // la marca ya está en el servidor
        b.mark(ride.date, ride.sport)
        b.syncer.sync()
        a.syncer.sync()  // llega lo de b mientras el aviso con «Deshacer» sigue en pantalla
        a.app.undo()  // UX T2: quita solo la marca de a
        a.syncer.sync()
        b.syncer.sync()
        assertEquals(setOf(ride), a.done)
        assertEquals(setOf(ride), b.done)
    }

    @Test
    fun anotherDeviceUploadingAtTheSameTimeIsRetried() = runTest {
        val (a, b) = pair()
        a.syncer.sync(create = true)
        b.syncer.sync()
        a.mark(run.date, run.sport)
        b.mark(swim.date, swim.sport)
        server.beforeNextPut = { b.syncer.sync() }  // b sube justo antes que a
        a.syncer.sync()  // 409 → vuelve a bajar, combina y sube
        b.syncer.sync()
        assertEquals(setOf(run, swim), a.done)
        assertEquals(setOf(run, swim), b.done)
    }

    @Test
    fun whatAnotherDeletesDuringARetryDoesNotComeBack() = runTest {
        val (a, b) = pair()
        a.syncer.sync(create = true)
        b.syncer.sync()
        b.mark(swim.date, swim.sport)
        b.syncer.sync()
        a.mark(run.date, run.sport)
        server.beforeNextPut = { b.app.unmarkDone(swim.date, swim.sport); b.syncer.sync() }  // a ya la había bajado
        a.syncer.sync()
        b.syncer.sync()
        assertEquals(setOf(run), a.done)
        assertEquals(setOf(run), b.done)
    }

    /**
     * Tres dispositivos que apuntan, borran y sincronizan en cualquier orden, también a la vez: acaban iguales. Cada uno toca
     * solo lo suyo, así que lo que queda se sabe de antemano: ni se pierde nada ni vuelve nada borrado.
     */
    @Test
    fun anyOrderOfChangesAndSyncsEndsEqualWithoutLosingAnything() = runTest {
        val sports = listOf("running", "cycling", "swimming_pool")  // el deporte de cada dispositivo
        for (seed in 1..20) {
            val azar = Random(seed)
            val server = FakeServer()
            val keys = deriveKeys(SyncCode.generate())
            val devices = List(3) { Device(server, keys) }
            devices[0].syncer.sync(create = true)
            devices.drop(1).forEach { it.syncer.sync() }
            val expected = mutableSetOf<ManualDone>()
            val weights = mutableMapOf<String, Double>()
            repeat(40) {
                val n = azar.nextInt(3)
                val d = devices[n]
                val date = "2026-10-${(10 + azar.nextInt(15))}"
                when (azar.nextInt(6)) {
                    0, 1 -> if (expected.add(ManualDone(date, sports[n]))) d.mark(date, sports[n])
                    2 -> expected.filter { it.sport == sports[n] }.randomOrNull(azar)?.let { expected -= it; d.app.unmarkDone(it.date, it.sport) }
                    3 -> if (n == 0) (60 + azar.nextInt(20)).toDouble().let { weights[date] = it; d.app.logMeasure("weight", it, date) }
                    4 -> d.syncer.sync()
                    else -> {
                        val other = devices[(n + 1) % 3]
                        server.beforeNextPut = { other.syncer.sync() }  // otro sube justo antes
                        d.syncer.sync()
                        server.beforeNextPut = null
                    }
                }
            }
            repeat(2) { devices.forEach { it.syncer.sync() } }
            devices.forEachIndexed { i, d ->
                assertEquals(expected, d.done, "semilla $seed, dispositivo $i")
                assertEquals(weights, d.app.data.measurements.associate { it.date to it.value }, "semilla $seed, dispositivo $i")
            }
        }
    }

    @Test
    fun joiningWithoutACopyFailsInsteadOfCreatingOne() = runTest {
        val (a, _) = pair()
        assertEquals(404, assertFailsWith<SyncException> { a.syncer.sync() }.status)
        assertTrue(server.copies.isEmpty())
    }

    @Test
    fun deletedCopyNeverDeletesLocalData() = runTest {
        val (a, b) = pair()
        a.mark(run.date, run.sport)
        a.syncer.sync(create = true)
        b.syncer.sync()
        a.syncer.deleteRemote()
        assertFalse(a.syncer.active)
        assertEquals(404, assertFailsWith<SyncException> { b.syncer.sync() }.status)
        assertEquals(setOf(run), b.done)
    }

    @Test
    fun olderCopyThanLastSeenIsRejected() = runTest {
        val (a, _) = pair()
        a.syncer.sync(create = true)
        a.mark(run.date, run.sport)
        a.syncer.sync()  // versión 2
        server.copies[a.keys.bearer] = 1L to server.copies[a.keys.bearer]!!.second  // el servidor vuelve atrás
        assertEquals(409, assertFailsWith<SyncException> { a.syncer.sync() }.status)
        assertEquals(setOf(run), a.done)
    }

    private fun cache(at: String) = IntervalsCache(JsonObject(emptyMap()), emptyList(), emptyList(), at)

    @Test
    fun intervalsCopyTravelsToTheOtherDevices() = runTest {
        val (a, b) = pair()
        a.app.replaceData(a.app.data.copy(intervalsAthlete = "i123", cache = cache("2026-11-02T08:00")))
        a.syncer.sync(create = true)
        val (version, blob) = server.copies.getValue(a.keys.bearer)
        val uploaded = Json { ignoreUnknownKeys = true }.decodeFromString<AppData>(open(a.keys, blob, version).decodeToString())
        assertEquals(cache("2026-11-02T08:00"), uploaded.cache)
        b.syncer.sync()
        assertEquals(cache("2026-11-02T08:00"), b.app.data.cache)  // b no está conectado y la ve igual
        // Los dos la refrescan: se queda la más reciente
        a.app.replaceData(a.app.data.copy(cache = cache("2026-11-03T09:00")))
        b.app.replaceData(b.app.data.copy(cache = cache("2026-11-03T07:00")))
        a.syncer.sync(); b.syncer.sync(); a.syncer.sync()
        assertEquals(cache("2026-11-03T09:00"), a.app.data.cache)
        assertEquals(cache("2026-11-03T09:00"), b.app.data.cache)
    }

    @Test
    fun disconnectingIntervalsRemovesItsCopyEverywhere() = runTest {
        val (a, b) = pair()
        a.app.replaceData(a.app.data.copy(intervalsAthlete = "i123", cache = cache("2026-11-02T08:00")))
        a.syncer.sync(create = true)
        b.syncer.sync()
        b.app.replaceData(b.app.data.copy(intervalsAthlete = null, cache = null))  // como al desconectar
        b.syncer.sync(); a.syncer.sync()
        assertNull(a.app.data.cache)
        assertNull(a.app.data.intervalsAthlete)
    }

    @Test
    fun appsSyncThroughTheCore() = runTest {
        val a = BrivelApp(Store(), Store(), { LocalDate(2026, 11, 2) }, server.engine)
        val b = BrivelApp(Store(), Store(), { LocalDate(2026, 11, 2) }, server.engine)
        a.markDone(run.date, run.sport)
        val code = a.createSync()
        assertEquals(code, a.syncCode)
        b.joinSync(code.lowercase().chunked(3).joinToString(" "))
        assertEquals(setOf(run), b.data.manualDone.toSet())
        b.markDone(ride.date, ride.sport)
        assertNull(b.syncDevices())
        a.syncDevices()
        assertEquals(setOf(run, ride), a.data.manualDone.toSet())
        assertEquals(404, assertFailsWith<SyncException> { BrivelApp(Store(), Store(), { LocalDate(2026, 11, 2) }, server.engine)
            .joinSync(SyncCode.generate().text) }.status)
        a.deleteAll()
        assertNull(a.syncCode)
        assertNull(a.syncDevices())  // sin código no hace nada
    }

    @Test
    fun deleteAllStopsSyncingSoItIsNotPropagated() = runTest {
        val (a, _) = pair()
        a.mark(run.date, run.sport)
        a.syncer.sync(create = true)
        a.app.deleteAll()
        assertFalse(a.syncer.active)
    }
}
