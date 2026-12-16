package app.brivel.app

import app.brivel.sync.SYNC_COPY_UNREADABLE
import app.brivel.sync.SyncException
import app.brivel.sync.unpad
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Los errores en llano (UX T7.3): «No se ha podido {acción}. {Qué hacer}.», sin códigos ni palabras internas. */
class ErrorTextsTest {
    @Test fun aFailedConnectionIsTheNetworkText() {
        assertEquals(NETWORK_TEXT, userMessage(IOException("Unable to resolve host")))
        assertEquals(NETWORK_TEXT, userMessage(IllegalStateException("x", IOException("sin red"))))
    }

    @Test fun anInternalErrorShowsTheUnexpectedTextAndKeepsTheCause() {
        val e = assertFailsWith<InternalError> { requireInternal(false) { "Tipo de serie no válido" } }
        assertEquals(UNEXPECTED_TEXT, userMessage(e))
        assertEquals("Tipo de serie no válido", e.cause?.message)
    }

    @Test fun anUnknownErrorIsUnexpectedAndAnActionKeepsItsOwnText() {
        assertEquals(UNEXPECTED_TEXT, userMessage(RuntimeException("boom")))
        assertEquals(FailedAction.GARMIN.text, userMessage(RuntimeException("boom"), FailedAction.GARMIN))
        assertEquals(FailedAction.WATCH.text, userMessage(IllegalStateException(""), FailedAction.WATCH))
        assertEquals("Ponle un nombre a la rutina", userMessage(IllegalArgumentException("Ponle un nombre a la rutina")))
        assertEquals("Hola", userMessage(SyncException(404, "Hola"), FailedAction.SYNC))
    }

    @Test fun anUnreadableCopyDoesNotSayPaddingOrVersion() {
        assertEquals(SYNC_COPY_UNREADABLE, assertFailsWith<SyncException> { unpad(ByteArray(4)) }.message)
    }

    @Test fun noTextShowsInternalWordsOrCodes() {
        val all = listOf(UNEXPECTED_TEXT, NETWORK_TEXT, SYNC_COPY_UNREADABLE, IMPORT_FORMATS, INTERVALS_RESTART, GARMIN_DOWN, GARMIN_SLOW,
            GARMIN_EXPIRED, GARMIN_UNLINKED, GARMIN_NEWER, GARMIN_NOT_LINKED) + FailedAction.entries.map { it.text }
        for (t in all) assertFalse(Regex("wellness|HTTP|bytes|\\b[45]\\d\\d\\b|No se pudo", RegexOption.IGNORE_CASE).containsMatchIn(t), t)
        assertTrue(FailedAction.entries.all { it.text.startsWith("No se ha podido ") })
    }
}
