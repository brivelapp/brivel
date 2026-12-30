package app.brivel.app

import app.brivel.sync.SYNC_OFFLINE

// Los errores que ve el usuario, en un solo sitio (UX T7.3, R8 §P7): «No se ha podido {acción}. {Qué hacer}.» Las tres
// apps pintan estos textos tal cual; ninguna escribe el suyo ni enseña el mensaje crudo de la red.

/** Lo imprevisto: algo que la interfaz ya impide o que no sabemos explicar. La causa se queda en `cause`, para quien depura. */
const val UNEXPECTED_TEXT = "Algo no ha ido bien y no se ha guardado. Vuelve a intentarlo; si se repite, cierra Brivel y ábrelo otra vez."

/** Sin red: el mismo texto que la sincronización (T6). */
const val NETWORK_TEXT = SYNC_OFFLINE

/** Un error interno: el usuario ve `UNEXPECTED_TEXT` y `detail` queda como causa. */
class InternalError(detail: String) : IllegalArgumentException(UNEXPECTED_TEXT, IllegalStateException(detail))

/** `require` de lo que la interfaz ya impide: el usuario no ve el motivo, solo `UNEXPECTED_TEXT`. */
internal inline fun requireInternal(ok: Boolean, detail: () -> String) { if (!ok) throw InternalError(detail()) }

/** La acción que falló y qué hacer; es el texto cuando el error no trae uno propio. */
enum class FailedAction(val text: String) {
    SYNC("No se ha podido sincronizar. Revisa tu conexión y pulsa «Sincronizar ahora»."),
    INTERVALS("No se ha podido conectar con intervals.icu. Revisa tu conexión y pulsa «Conectar con intervals.icu» otra vez."),
    GARMIN("No se ha podido conectar con Garmin. Revisa tu conexión y pulsa «Conectar Garmin Connect™» otra vez."),
    WATCH("No se ha podido enviar al reloj. Revisa tu conexión y pulsa «Enviar al reloj» otra vez."),
    IMPORT("No se ha podido importar la actividad. Elige el archivo otra vez o expórtalo de nuevo desde tu reloj o app."),
}

const val GARMIN_DOWN = "Garmin no responde ahora mismo. Vuelve a intentarlo dentro de un rato."
const val GARMIN_SLOW = "Garmin tarda en responder. Pulsa «Conectar Garmin Connect™» otra vez."
const val GARMIN_EXPIRED = "La conexión con Garmin ha caducado. Pulsa «Conectar Garmin Connect™» para empezar de nuevo."
const val GARMIN_UNLINKED = "Garmin se ha desconectado. Pulsa «Conectar Garmin Connect™» si quieres seguir."
const val GARMIN_NEWER = "Este envío de Garmin es de una versión más nueva de Brivel. Actualiza Brivel y vuelve a intentarlo."
const val GARMIN_PAUSED = "Garmin está en pausa: la política de privacidad ha cambiado. Acéptala en Perfil → Ajustes → Garmin Connect™."
const val GARMIN_NOT_LINKED = "No hay ningún reloj conectado. Conecta Garmin en Perfil → Ajustes."

/** Nombre de la clase y de sus padres: así se reconoce un fallo de red sin depender del motor (OkHttp, Darwin, JS). */
private fun Throwable.names(): Sequence<String> = generateSequence(this) { it.cause }.take(4).map { it::class.simpleName.orEmpty() }

private val NETWORK_NAMES = Regex("IOException|UnknownHost|SocketTimeout|ConnectException|ConnectTimeout|HttpRequestTimeout|SSLException")

fun isNetworkError(e: Throwable): Boolean = e !is IllegalArgumentException && e.names().any { NETWORK_NAMES.containsMatchIn(it) }

/**
 * El texto de un error para pintarlo: el de la red, el propio si ya viene en llano (IllegalArgument/IllegalState, la
 * sincronización, Garmin) y, si no trae nada, el de la acción o `UNEXPECTED_TEXT`.
 */
fun userMessage(e: Throwable, action: FailedAction? = null): String = when {
    isNetworkError(e) -> NETWORK_TEXT
    e is IllegalArgumentException || e is IllegalStateException || e is app.brivel.sync.SyncException || e is GarminException ->
        e.message?.takeIf { it.isNotBlank() } ?: action?.text ?: UNEXPECTED_TEXT
    else -> action?.text ?: UNEXPECTED_TEXT
}

/** Un archivo que no se lee como actividad. */
const val IMPORT_FORMATS = "No se ha podido leer el archivo. Brivel importa actividades en FIT, GPX o TCX: expórtala en uno de esos formatos desde tu reloj o app."

/** intervals.icu devolvió algo que no cuadra o la conexión caducó: no hay nada que arreglar salvo empezar de nuevo. */
const val INTERVALS_RESTART = "intervals.icu no ha terminado la conexión. Pulsa «Conectar con intervals.icu» para empezar de nuevo."
