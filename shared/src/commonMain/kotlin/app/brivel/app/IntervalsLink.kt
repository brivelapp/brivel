@file:OptIn(kotlin.time.ExperimentalTime::class)  // Clock e Instant de kotlin.time (espera tras un 429)

package app.brivel.app

import app.brivel.engine.Profile
import app.brivel.engine.WorkoutEvent
import app.brivel.engine.plusDays
import app.brivel.engine.strengthEvent
import app.brivel.engine.workoutEvent
import app.brivel.intervals.INTERVALS_CLIENT_ID
import app.brivel.intervals.INTERVALS_SCOPES
import app.brivel.intervals.IntervalsClient
import app.brivel.intervals.IntervalsException
import app.brivel.intervals.exchangeIntervalsCode
import app.brivel.intervals.str
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlin.io.encoding.Base64
import app.brivel.sync.SyncClient
import app.brivel.sync.SyncCode
import app.brivel.sync.Syncer
import app.brivel.sync.deriveKeys
import io.ktor.client.engine.HttpClientEngine
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json

internal const val API_KEY = "intervals.apiKey"  // cuentas vinculadas con clave antes de OAuth (2026-11-07)
internal const val INTERVALS_TOKEN = "intervals.token"  // token de OAuth, en el almacén seguro
internal const val INTERVALS_PKCE = "intervals.pkce"  // "state verificador" mientras se conecta

/**
 * intervals.icu: conectar por OAuth con PKCE, sincronizar y cumplir sus condiciones de la API (desde el 2026-12-31: solo
 * OAuth, esperar tras un 429, dejar de acceder sin permiso). Sacado de BrivelApp el 2026-12-02 (auditoría: el archivo
 * pasaba de 1.100 líneas); BrivelApp conserva los métodos públicos que llaman Swift y la web y delega aquí.
 */
internal class IntervalsLink(private val app: BrivelApp) {

    val linkedAthlete: String? get() = app.data.intervalsAthlete?.takeIf { app.secrets.read(INTERVALS_TOKEN) != null }

    // Condiciones de la API de intervals.icu desde el 2026-12-31 (aviso del 2026-12-01): solo OAuth, esperar tras un 429
    // y dejar de acceder en cuanto el atleta retira el permiso
    private var pausedUntil = Instant.DISTANT_PAST

    fun client(): IntervalsClient? {
        val athlete = app.data.intervalsAthlete ?: return null
        val token = app.secrets.read(INTERVALS_TOKEN)
        if (token == null) {
            // Vinculada con clave antes de OAuth (2026-11-07): ya no vale; se borra con su copia y hay que volver a conectar
            if (app.secrets.read(API_KEY) != null) unlink()
            return null
        }
        val left = pausedUntil - Clock.System.now()
        if (left.isPositive()) throw IllegalStateException(
            "intervals.icu ha pedido esperar: vuelve a probar en ${left.inWholeMinutes + 1} min")
        return IntervalsClient(athlete, token, app.httpEngine, oauth = true)
    }

    /** Pone su título a las actividades de las 2 últimas semanas que aún no lo tienen; devuelve las ya renombradas. */
    private suspend fun renameRecent(c: IntervalsClient, activities: List<kotlinx.serialization.json.JsonObject>, now: LocalDate): Set<String> {
        var renamed = app.data.renamed
        for (a in activities.filter { it["start_date_local"].str().orEmpty() >= now.plusDays(-14).toString() }) {
            val id = a["id"].str() ?: continue
            val title = activityTitle(a) ?: continue
            if (id in renamed || a["name"].str() == title) continue
            // Un nombre que no se pudo poner no para la sincronización, salvo si piden esperar o retiran el permiso
            try { c.renameActivity(id, title); renamed = renamed + id }
            catch (e: IntervalsException) { if (e.status in setOf(401, 403, 429)) throw e }
        }
        return renamed
    }

    /** Lo que exigen sus condiciones ante sus errores: tras un 429, esperar; sin permiso (401, 403), desvincular y borrar la copia. */
    fun failed(e: IntervalsException): Exception = when (e.status) {
        429 -> {
            pausedUntil = Clock.System.now() + (e.retryAfterSeconds ?: 60).seconds
            IllegalStateException("intervals.icu ha pedido esperar un poco antes de volver a sincronizar", e)
        }
        401, 403 -> {
            unlink()
            IllegalStateException("intervals.icu ya no da permiso a Brivel: se ha desvinculado y borrado su copia. Vuelve a conectar si quieres", e)
        }
        else -> e
    }

    /**
     * Primer paso de conectar: la dirección de intervals.icu que se abre en el navegador. Al aceptar, intervals.icu vuelve
     * a `redirect` (brivel://intervals en las apps, brivel.app/intervals en la web) y entonces `finishIntervals`.
     */
    suspend fun start(redirect: String): String {
        val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val verifier = b64.encode(CryptographyRandom.Default.nextBytes(32))
        val state = b64.encode(CryptographyRandom.Default.nextBytes(16))
        val challenge = b64.encode(CryptographyProvider.Default.get(SHA256).hasher().hash(verifier.encodeToByteArray()))
        app.secrets.write(INTERVALS_PKCE, "$state $verifier")
        return URLBuilder("https://intervals.icu/oauth/authorize").apply {
            parameters.append("client_id", INTERVALS_CLIENT_ID)
            parameters.append("redirect_uri", redirect)
            parameters.append("scope", INTERVALS_SCOPES)
            parameters.append("state", state)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
        }.buildString()
    }

    /** De vuelta de intervals.icu (la dirección completa, con ?code=…&state=…): canjea el código y descarga los datos. */
    suspend fun finish(callback: String) {
        val pkce = app.secrets.read(INTERVALS_PKCE)?.split(' ')
            ?: throw IllegalStateException("La conexión con intervals.icu caducó: vuelve a empezar")
        app.secrets.write(INTERVALS_PKCE, null)
        val params = Url(callback).parameters
        if (params["error"] != null) throw IllegalArgumentException("No has dado permiso en intervals.icu")
        // El state que mandamos: sin él, otra web podría colar su propia cuenta de intervals.icu
        require(params["state"] == pkce[0]) { "La vuelta de intervals.icu no es de esta conexión: vuelve a empezar" }
        val code = params["code"] ?: throw IllegalArgumentException("intervals.icu no devolvió el código")
        val (token, athlete) = try {
            exchangeIntervalsCode(code, pkce[1], app.httpEngine)
        } catch (e: IntervalsException) {
            throw IllegalArgumentException("intervals.icu respondió ${e.status}: vuelve a empezar", e)
        }
        app.secrets.write(INTERVALS_TOKEN, token)
        app.secrets.write(API_KEY, null)
        app.save(app.data.copy(intervalsAthlete = athlete))
        sync()
    }

    /** Desvincula; con OAuth, antes retira el permiso en intervals.icu (sin red, se desvincula igual aquí). */
    suspend fun disconnect() {
        runCatching { client() }.getOrNull()?.let { c -> runCatching { c.disconnectApp() }; c.close() }
        unlink()
    }

    fun unlink() {
        app.secrets.write(API_KEY, null)
        app.secrets.write(INTERVALS_TOKEN, null)
        app.save(app.data.copy(intervalsAthlete = null, cache = null))
    }

    /** Descarga lo necesario y lo guarda en el móvil; renombra las actividades recientes si el usuario lo quiere. */
    suspend fun sync() {
        val c = client() ?: return
        try {
            val now = app.today()
            val athlete = c.athlete()
            val wellness = c.wellness(now.plusDays(-365), now)
            val activities = c.activities(now.plusDays(-365), now)
            val renamed = if (app.data.profile?.renameActivities != false) renameRecent(c, activities, now) else app.data.renamed
            val fixed = activities.map { a ->
                val id = a["id"].str()
                val title = activityTitle(a)
                if (id != null && id in renamed && title != null) kotlinx.serialization.json.JsonObject(
                    a + ("name" to kotlinx.serialization.json.JsonPrimitive(title))) else a
            }
            app.save(app.data.copy(cache = IntervalsCache(athlete, wellness, fixed, now.toString()), renamed = renamed))
        } catch (e: IntervalsException) {
            throw failed(e)
        } finally {
            c.close()
        }
    }
}
