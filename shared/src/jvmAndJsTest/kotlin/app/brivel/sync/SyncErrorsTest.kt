package app.brivel.sync

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** La tabla de P8 (UX T6): una prueba por fila, más los textos que ya vienen en llano y no se reescriben. */
class SyncErrorsTest {
    @Test fun noConnectionIsStatusZeroWithoutText() =
        assertEquals("Sin conexión. Tus datos siguen aquí; prueba cuando vuelva la red.", syncErrorText(0, null))

    @Test fun unauthorizedMeansTheDeviceIsNoLongerLinked() {
        val text = "Este dispositivo ya no está unido a tu copia. Vuelve a unirlo con el código."
        assertEquals(text, syncErrorText(401, "Falta el token de sincronización o no es válido"))
        assertEquals(text, syncErrorText(401, null))
    }

    @Test fun tooManyRequests() =
        assertEquals("Muchos intentos seguidos: prueba dentro de un minuto.", syncErrorText(429, "Demasiadas peticiones: espera un minuto"))

    @Test fun serverErrorsAndNonServerTextsAreTheServerBeingDown() {
        val text = "El servidor no responde ahora mismo: prueba dentro de un rato."
        assertEquals(text, syncErrorText(500, """{"otro":1}"""))
        assertEquals(text, syncErrorText(502, null))
        assertEquals(text, syncErrorText(503, "<html>"))
        assertEquals(text, syncErrorText(404, null))  // un 404 sin texto del servidor tampoco dice nada útil
    }

    @Test fun theTextsSyncerAlreadyWritesInPlainWordsAreNotRewritten() {
        for ((status, text) in listOf(
            404 to "La copia ya no está en el servidor: el código cambió o se borró. Tus datos siguen en este dispositivo. Para volver a sincronizar, únete con el código del otro dispositivo o activa una copia nueva.",
            404 to "No hay ninguna copia con ese código: revísalo en el otro dispositivo",
            409 to "La copia del servidor va por detrás de este dispositivo y no se ha cambiado nada. Vuelve a sincronizar dentro de un rato.",
            409 to "Otro dispositivo está subiendo cambios a la vez: prueba de nuevo en un momento",
            0 to SYNC_COPY_UNREADABLE,
        )) assertEquals(text, syncErrorText(status, text))
    }

    @Test fun joiningWithAWrongCodeKeepsItsOwnText() = runTest {
        val e = assertFailsWith<SyncException> { joining { throw SyncException(401, syncErrorText(401, null)) } }
        assertEquals(SYNC_BAD_CODE, e.message)
        assertFalse(isSyncUnlinked(e))
        // Otros fallos al unirse (sin red, 429) no se tocan
        assertEquals(SYNC_OFFLINE, assertFailsWith<SyncException> { joining { throw SyncException(0, SYNC_OFFLINE) } }.message)
    }

    @Test fun onlyTheUnlinkedTextGetsTheRejoinAction() {
        assertTrue(isSyncUnlinked(SyncException(401, SYNC_UNLINKED)))
        assertFalse(isSyncUnlinked(SyncException(429, SYNC_TOO_MANY)))
        assertFalse(isSyncUnlinked(IllegalStateException(SYNC_UNLINKED)))
    }
}
