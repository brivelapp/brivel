package app.brivel.app

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.algorithms.XDH
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

/** Cifra como brivel-garmin/src/seal.ts: X25519 efímera, HKDF-SHA256 con las dos públicas de sal y AES-256-GCM. */
private suspend fun seal(recipient: ByteArray, plain: String): ByteArray {
    val p = CryptographyProvider.Default
    val xdh = p.get(XDH)
    val eph = xdh.keyPairGenerator(XDH.Curve.X25519).generateKey()
    val epk = eph.publicKey.encodeToByteArray(XDH.PublicKey.Format.RAW)
    val peer = xdh.publicKeyDecoder(XDH.Curve.X25519).decodeFromByteArray(XDH.PublicKey.Format.RAW, recipient)
    val shared = eph.privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(peer)
    val key = p.get(HKDF).secretDerivation(SHA256, 32.bytes, salt = epk + recipient, info = "brivel-garmin-1".encodeToByteArray())
        .deriveSecretToByteArray(shared)
    val cipher = p.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, key).cipher()
    return byteArrayOf(1) + epk + cipher.encrypt(plain.encodeToByteArray())
}

/** El relevo de Garmin en pequeño: /start guarda la clave pública, /claim da el token y el buzón entrega y borra. */
private class FakeRelay {
    var publicKey: ByteArray? = null
    var pendingClaims = 1  // un 202 antes del token, como mientras Garmin aún no ha vuelto
    val inbox = mutableListOf<Pair<Long, ByteArray>>()
    var disconnected = false
    var offline = false
    val sent = mutableListOf<String>()
    val pruned = mutableListOf<String>()

    val engine = MockEngine { request ->
        if (offline) throw java.io.IOException("sin red")
        val path = request.url.encodedPath.removePrefix("/api/garmin")
        val authorized = request.headers[HttpHeaders.Authorization] == "Bearer buzon" && !disconnected
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (path) {
            "/start" -> {
                val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                publicKey = b64.decode(body["key"]!!.jsonPrimitive.content)
                respond("""{"url":"https://connect.garmin.com/oauth2Confirm?x=1","state":"st"}""", HttpStatusCode.OK, json)
            }
            "/claim" -> if (pendingClaims-- > 0) respond("", HttpStatusCode.Accepted) else respond("""{"token":"buzon"}""", HttpStatusCode.OK, json)
            "/inbox" -> if (!authorized) respond("""{"error":"Falta el token"}""", HttpStatusCode.Unauthorized, json)
                else respond("""{"items":[${inbox.joinToString { """{"id":${it.first},"data":"${b64.encode(it.second)}"}""" }}],"more":false}""", HttpStatusCode.OK, json)
            "/inbox/ack" -> {
                val upTo = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject["upTo"]!!.jsonPrimitive.content.toLong()
                inbox.removeAll { it.first <= upTo }
                respond("", HttpStatusCode.NoContent)
            }
            "/disconnect" -> respond("", HttpStatusCode.NoContent).also { disconnected = true; inbox.clear() }
            "/workouts" -> respond("", HttpStatusCode.NoContent).also { sent += request.body.toByteArray().decodeToString() }
            "/workouts/prune" -> respond("", HttpStatusCode.NoContent).also { pruned += request.body.toByteArray().decodeToString() }
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
}

class GarminRelayTest {
    @Test
    fun connectPullAndDisconnect() = runTest {
        val relay = FakeRelay()
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 3) }, relay.engine)
        assertFalse(app.garminConnected)
        assertTrue(app.startGarmin().startsWith("https://connect.garmin.com/"))
        assertEquals(32, relay.publicKey!!.size)

        relay.inbox += 1L to seal(relay.publicKey!!, """{"v":1,"days":[{"date":"2026-11-03","hrv":47.0}]}""")
        relay.inbox += 2L to seal(relay.publicKey!!, """{"v":1,"workouts":[{"id":"garmin-77","sport":"running","start":"2026-11-03T08:00:00","minutes":45.0,"device":"Forerunner 965"}]}""")
        // Una vuelta sin código (la abre otra app) no gasta la conexión a medias
        assertEquals(GARMIN_EXPIRED, assertFailsWith<GarminException> { app.finishGarmin("brivel://garmin") }.message)
        assertEquals(2, app.finishGarmin("brivel://garmin?codigo=vuelta"))
        assertTrue(app.garminConnected)
        assertEquals(47.0, app.data.garmin!!.days.single().hrv)
        assertEquals("Forerunner 965", app.data.garmin!!.workouts.single().device)
        assertTrue(relay.inbox.isEmpty())  // descargado: el servidor lo borra
        assertEquals(0, app.pullGarmin())

        // Otro dispositivo de la misma sesión recibe la conexión por la sincronización y abre el buzón
        val other = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 3) }, relay.engine)
        val link = Json.decodeFromString<GarminLink>(app.garminLinkJson()!!)
        other.setGarminLink(link.privateKey, link.publicKey, link.token)
        relay.inbox += 3L to seal(relay.publicKey!!, """{"v":1,"days":[{"date":"2026-11-04","steps":5000.0}]}""")
        assertEquals(1, other.pullGarmin())
        assertEquals(5000.0, other.data.garmin!!.days.single().steps)
        assertFalse("garminLink\": {" in app.exportJson())  // el token y la clave no salen al exportar

        app.disconnectGarmin()
        assertFalse(app.garminConnected)
        assertEquals(401, assertFailsWith<GarminException> { other.pullGarmin() }.status)  // desconectado para todos
        assertFalse(other.garminConnected)
        assertEquals(1, app.data.garmin!!.workouts.size)  // lo descargado se queda
        assertEquals(0, app.pullGarmin())
    }

    @Test
    fun `con una politica anterior Garmin se para hasta aceptarla y no pierde nada`() = runTest {
        val relay = FakeRelay().apply { pendingClaims = 0 }
        val store = MemoryStore()
        val app = BrivelApp(store, MemoryStore(), { LocalDate(2026, 12, 30) }, relay.engine)
        assertFalse(app.garminNeedsConsent)  // sin conectar no hay nada que aceptar
        app.startGarmin()
        app.finishGarmin("brivel://garmin?codigo=vuelta")
        assertFalse(app.garminNeedsConsent)
        store.write("brivel.garminConsent", "2026-11-04 2026-11-04.5")
        relay.inbox += 1L to seal(relay.publicKey!!, """{"v":1,"days":[{"date":"2026-12-30","steps":5000.0}]}""")
        assertTrue(app.garminNeedsConsent)
        assertEquals(GARMIN_PAUSED, assertFailsWith<GarminException> { app.pullGarmin() }.message)
        assertTrue(app.garminConnected)
        assertEquals(1, relay.inbox.size)  // sigue en el relevo
        app.acceptGarminPolicy()
        assertEquals(1, app.pullGarmin())
    }

    @Test
    fun oneBrokenDeliveryDoesNotBlockTheMailbox() = runTest {
        val relay = FakeRelay().apply { pendingClaims = 0 }
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 12, 30) }, relay.engine)
        app.startGarmin()
        app.finishGarmin("brivel://garmin?codigo=vuelta")
        val good = seal(relay.publicKey!!, """{"v":1,"days":[{"date":"2026-12-29","steps":5000.0}]}""")
        relay.inbox += 1L to seal(relay.publicKey!!, "{roto")
        relay.inbox += 2L to good.copyOf().also { it[60] = (it[60] + 1).toByte() }  // alterado por el camino: no descifra
        relay.inbox += 3L to byteArrayOf(1, 2, 3)
        relay.inbox += 4L to good
        app.pullGarmin()
        assertEquals(5000.0, app.data.garmin!!.days.single().steps)
        assertTrue(relay.inbox.isEmpty())
        // De una versión más nueva: se queda hasta actualizar
        relay.inbox += 5L to seal(relay.publicKey!!, """{"v":2}""")
        assertEquals(GARMIN_NEWER, assertFailsWith<GarminException> { app.pullGarmin() }.message)
        assertEquals(1, relay.inbox.size)
    }

    @Test
    fun deletingEverythingDisconnectsGarminFirst() = runTest {
        val relay = FakeRelay().apply { pendingClaims = 0 }
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 3) }, relay.engine)
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "none", cardio = listOf("running"),
            days = mapOf("MON" to 60)))
        app.startGarmin()
        app.finishGarmin("brivel://garmin?codigo=vuelta")
        assertTrue("Garmin se desconecta" in app.deleteAllText("móvil"))
        app.deleteAllAndDisconnect()
        assertTrue(relay.disconnected)  // el servidor deja de recibir sus datos (UX-R03c-006)
        assertNull(app.data.profile)
        assertFalse("Garmin" in app.deleteAllText("móvil"))
    }

    @Test
    fun withoutNetworkDeletingKeepsEverything() = runTest {
        val relay = FakeRelay().apply { pendingClaims = 0 }
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 3) }, relay.engine)
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "none", cardio = listOf("running"),
            days = mapOf("MON" to 60)))
        app.startGarmin()
        app.finishGarmin("brivel://garmin?codigo=vuelta")
        relay.offline = true
        assertEquals(DELETE_GARMIN_FAILED, assertFailsWith<IllegalStateException> { app.deleteAllAndDisconnect() }.message)
        assertTrue(app.garminConnected)
        assertNotNull(app.data.profile)  // sin desconectar no se borra nada
    }

    @Test
    fun disconnectedFromGarminConnectForgetsTheMailbox() = runTest {
        val relay = FakeRelay().apply { pendingClaims = 0 }
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 3) }, relay.engine)
        app.startGarmin()
        app.finishGarmin("brivel://garmin?codigo=vuelta")
        relay.disconnected = true  // el usuario quitó el permiso en Garmin Connect
        assertEquals(401, assertFailsWith<GarminException> { app.pullGarmin() }.status)
        assertFalse(app.garminConnected)
    }

    @Test
    fun whatLeavesThePlanLeavesTheWatch() = runTest {
        val relay = FakeRelay()
        val sunday = LocalDate(2026, 10, 25)
        fun freeDay(a: BrivelApp, from: LocalDate, slot: String) = generateSequence(from.plusDays(1)) { it.plusDays(1) }
            .takeWhile { it <= sunday }.firstOrNull { d -> a.day(d.toString()).items.none { it.slot == slot } }
        val (app, today, item) = (0..5).firstNotNullOf { d ->
            val date = LocalDate(2026, 10, 19).plusDays(d)
            val a = BrivelApp(MemoryStore(), MemoryStore(), { date }, relay.engine)
            a.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "none", cardio = listOf("running"),
                days = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").associateWith { 60 }))
            a.setGoal(GoalKind.FITNESS)
            a.setGarminLink("a", "b", "buzon")
            a.day(date.toString()).items.firstOrNull { freeDay(a, date, it.slot) != null }?.let { Triple(a, date, it) }
        }
        app.retireFromWatch()  // nada enviado: no llama
        app.sendToday()
        assertEquals(1, relay.sent.size)
        app.retireFromWatch()  // sigue en el plan: no llama
        assertTrue(relay.pruned.isEmpty())
        app.moveSession(today.toString(), item.slot, freeDay(app, today, item.slot).toString())
        assertTrue(app.day(today.toString()).items.none { it.slot == item.slot })
        app.retireFromWatch()
        assertEquals(1, relay.pruned.size)
        assertTrue("\"date\":\"$today\"" in relay.pruned.single())
        assertFalse("\"${WATCH_SPORT[item.sport]}\"" in relay.pruned.single())
        app.retireFromWatch()  // ya retirada: no repite
        assertEquals(1, relay.pruned.size)
    }
}
