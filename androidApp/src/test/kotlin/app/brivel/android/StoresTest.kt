package app.brivel.android

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Lo que guarda la app en el móvil: los ficheros de las actividades, enteros o los de antes, nunca a medias. */
@RunWith(RobolectricTestRunner::class)
class StoresTest {
    private val context = RuntimeEnvironment.getApplication()
    private val carpeta = File(context.filesDir, "activities")

    @Test fun unaActividadSeGuardaSeCambiaYSeBorra() {
        val store = PrefsStore(context)
        assertNull(store.read("brivel.activity.garmin-1"))
        store.write("brivel.activity.garmin-1", "uno")
        store.write("brivel.activity.garmin-1", "dos ñ")
        assertEquals("dos ñ", PrefsStore(context).read("brivel.activity.garmin-1"))
        store.write("brivel.activity.garmin-1", null)
        assertNull(store.read("brivel.activity.garmin-1"))
        assertEquals(emptyList(), carpeta.list().orEmpty().toList())
    }

    @Test fun unIdRaroNoSaleDeSuCarpeta() {
        PrefsStore(context).write("brivel.activity.../../shared_prefs/brivel", "x")
        assertEquals(listOf(true), carpeta.listFiles().orEmpty().map { it.canonicalPath.startsWith(carpeta.canonicalPath) })
    }
}
