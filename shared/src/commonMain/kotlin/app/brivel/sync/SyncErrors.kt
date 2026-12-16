package app.brivel.sync

// Los errores de red de la sincronización, en llano y en un solo sitio (UX T6, P8): las tres plataformas pintan estos
// textos tal cual. El servidor y las excepciones del sistema hablan de otra manera (o en inglés); aquí se traducen.

const val SYNC_OFFLINE = "Sin conexión. Tus datos siguen aquí; prueba cuando vuelva la red."
const val SYNC_UNLINKED = "Este dispositivo ya no está unido a tu copia. Vuelve a unirlo con el código."
const val SYNC_TOO_MANY = "Muchos intentos seguidos: prueba dentro de un minuto."
const val SYNC_SERVER_DOWN = "El servidor no responde ahora mismo: prueba dentro de un rato."
const val SYNC_TIMEOUT = "El servidor tarda demasiado en responder: prueba más tarde"
const val SYNC_BAD_CODE = "El código no es válido: revisa las letras"

/** La copia no se abre: dañada, alterada o sin versión. Los datos de aquí no se tocan. */
const val SYNC_COPY_UNREADABLE = "No se ha podido abrir la copia del servidor: puede estar dañada. Tus datos de aquí siguen intactos. Si se repite, bórrala en Ajustes → Otros dispositivos y actívala de nuevo."

/** La acción del aviso de `SYNC_UNLINKED`: abre la pantalla de unirse con el código. */
const val SYNC_REJOIN_ACTION = "Unirlo"

/**
 * El texto de un fallo de sincronización. `raw` es lo que mandó el servidor en su `{"error": …}` (null si no era del
 * servidor: un proxy, una caída) o el texto propio de Syncer (404, 409 y 0), que ya está en llano y se respeta.
 */
fun syncErrorText(status: Int, raw: String?): String = when {
    status == 401 -> SYNC_UNLINKED
    status == 429 -> SYNC_TOO_MANY
    status >= 500 -> SYNC_SERVER_DOWN
    raw.isNullOrBlank() -> if (status == 0) SYNC_OFFLINE else SYNC_SERVER_DOWN
    else -> raw
}

/** Si el aviso es el de «ya no estás unido»: las apps le ponen la acción `SYNC_REJOIN_ACTION`. */
fun isSyncUnlinked(e: Throwable?): Boolean = e is SyncException && e.status == 401 && e.message == SYNC_UNLINKED

/** Al unirse con un código, un 401 quiere decir que el código no es el de ninguna copia, no que el dispositivo se desunió. */
internal suspend fun <T> joining(block: suspend () -> T): T = try {
    block()
} catch (e: SyncException) {
    throw if (e.status == 401) SyncException(401, SYNC_BAD_CODE) else e
}
