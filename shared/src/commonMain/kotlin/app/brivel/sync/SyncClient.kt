package app.brivel.sync

// Cliente de /api/boveda (server/src/index.ts). Solo mueve bloques cifrados: el cifrado va en Vault.kt.

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Error del servidor de sincronización con su código HTTP y el texto que manda. */
class SyncException(val status: Int, message: String, cause: Throwable? = null) : Exception(message, cause)

/** La copia del servidor: el bloque cifrado y su versión. */
class Remote(val blob: ByteArray, val version: Long)

/** Las cuatro operaciones de /api/boveda. En la web van con fetch (web/WebSync.kt): ktor añadiría ~500 kB. */
interface SyncTransport {
    /** Null si no hay copia: el código cambió o se borró. */
    suspend fun download(): Remote?

    /** Crea la copia como versión 1. Null si ya existe una (otro dispositivo se adelantó). */
    suspend fun create(blob: ByteArray): Long?

    /** Guarda sobre `version`. Null si ya no es la última: otro dispositivo subió antes. */
    suspend fun update(blob: ByteArray, version: Long): Long?

    suspend fun delete()
}

/** `url`: https://brivel.app/api/boveda. `engine`: solo tests. */
class SyncClient(private val url: String, private val bearer: String, engine: HttpClientEngine? = null) : SyncTransport {
    private val http: HttpClient = (if (engine != null) HttpClient(engine) else HttpClient()).config {
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
    }

    private fun HttpRequestBuilder.auth() = header(HttpHeaders.Authorization, "Bearer $bearer")

    /** Sin red o sin respuesta a tiempo, el fallo del sistema (en inglés) pasa a ser el de la sincronización, en llano. */
    @Suppress("TooGenericExceptionCaught")  // cualquier fallo del motor HTTP es de red: sin conexión, DNS, TLS, corte
    private suspend fun <T> net(block: suspend () -> T): T = try {
        block()
    } catch (e: SyncException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpRequestTimeoutException) {
        throw SyncException(0, SYNC_TIMEOUT, e)
    } catch (e: Exception) {
        throw SyncException(0, syncErrorText(0, null), e)
    }

    override suspend fun download(): Remote? = net {
        val response = http.get(url) { auth() }
        if (response.status == HttpStatusCode.NotFound) null
        else Remote(ok(response).bodyAsBytes(), version(response))
    }

    override suspend fun create(blob: ByteArray): Long? = upload(blob, HttpHeaders.IfNoneMatch to "*")

    override suspend fun update(blob: ByteArray, version: Long): Long? = upload(blob, HttpHeaders.IfMatch to "\"$version\"")

    override suspend fun delete() = net {
        ok(http.delete(url) { auth() })
        Unit
    }

    private suspend fun upload(blob: ByteArray, precondition: Pair<String, String>): Long? = net {
        val response = http.put(url) {
            auth()
            header(precondition.first, precondition.second)
            contentType(ContentType.Application.OctetStream)
            setBody(blob)
        }
        if (response.status == HttpStatusCode.Conflict) null else version(ok(response))
    }

    private suspend fun ok(response: HttpResponse): HttpResponse {
        if (!response.status.isSuccess()) {
            // El servidor manda {"error": "…"} en español; si no (un proxy, una caída), syncErrorText lo dice en llano
            val text = response.bodyAsText()
            val message = runCatching { Json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
            throw SyncException(response.status.value, syncErrorText(response.status.value, message))
        }
        return response
    }

    private fun version(response: HttpResponse): Long =
        response.headers[HttpHeaders.ETag]?.trim('"')?.toLongOrNull()
            ?: throw SyncException(response.status.value, "El servidor no mandó la versión")
}
