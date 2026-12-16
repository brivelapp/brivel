package app.brivel.sync

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Lo que dice el cliente de sincronización cuando el servidor responde con un error. */
class SyncClientErrorsTest {
    private fun client(body: String, status: HttpStatusCode) =
        SyncClient("https://brivel.app/api/boveda", "token", MockEngine { respond(body, status) })

    @Test fun tooManyRequestsSaysItInPlainWords() = runTest {
        val e = assertFailsWith<SyncException> { client("""{"error":"Demasiadas subidas"}""", HttpStatusCode.TooManyRequests).download() }
        assertEquals(429 to SYNC_TOO_MANY, e.status to e.message)
    }

    @Test fun aRejectedTokenSaysTheDeviceIsNoLongerLinked() = runTest {
        val e = assertFailsWith<SyncException> { client("""{"error":"Falta el token de sincronización o no es válido"}""", HttpStatusCode.Unauthorized).download() }
        assertEquals(401 to SYNC_UNLINKED, e.status to e.message)
        assertTrue(isSyncUnlinked(e))
    }

    @Test fun aProxyPageOrAJsonWithoutErrorIsTheServerBeingDown() = runTest {
        assertEquals(SYNC_SERVER_DOWN, assertFailsWith<SyncException> { client("<html>" + "x".repeat(400), HttpStatusCode.BadGateway).download() }.message)
        assertEquals(SYNC_SERVER_DOWN, assertFailsWith<SyncException> { client("""{"otro":1}""", HttpStatusCode.InternalServerError).download() }.message)
    }

    @Test fun aServerMessageWithoutARuleIsKept() = runTest {
        val e = assertFailsWith<SyncException> { client("""{"error":"La copia es demasiado grande"}""", HttpStatusCode.PayloadTooLarge).create(byteArrayOf(1)) }
        assertEquals("La copia es demasiado grande", e.message)
    }

    @Test fun noNetworkSaysSoInPlainWords() = runTest {
        val offline = SyncClient("https://brivel.app/api/boveda", "token", MockEngine { throw IllegalStateException("Unable to resolve host") })
        assertEquals(0 to SYNC_OFFLINE, assertFailsWith<SyncException> { offline.download() }.let { it.status to it.message })
        assertEquals(SYNC_OFFLINE, assertFailsWith<SyncException> { offline.update(byteArrayOf(1), 1) }.message)
    }

    @Test fun aSuccessfulWriteWithoutVersionIsAnError() = runTest {
        val e = assertFailsWith<SyncException> { client("", HttpStatusCode.OK).create(byteArrayOf(1)) }
        assertEquals(SYNC_COPY_UNREADABLE, e.message)
    }
}
