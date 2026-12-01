package app.brivel.android

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Los km de una sesión son los de su propia app (la bici estática de la madre de Gabriel, 2026-12-01). */
class SessionMetersTest {
    private val start = Instant.parse("2026-11-30T18:00:00Z")
    private val end = Instant.parse("2026-11-30T18:45:00Z")
    private fun at(min: Long) = start.plusSeconds(min * 60)

    @Test fun otherAppsDistanceDoesNotCount() {
        // La app de la bici no apunta km; el móvil cuenta 1,2 km de pasos mientras pedalea
        val phone = Distance(at(5), at(40), "com.google.android.apps.fitness", 1200.0)
        assertNull(sessionMeters(start, end, "com.bike.app", listOf(phone)))
    }

    @Test fun ownDistanceCountsOnceEvenIfAnotherAppWroteToo() {
        val own = listOf(Distance(at(0), at(20), "com.bike.app", 6000.0), Distance(at(20), at(45), "com.bike.app", 7500.0))
        val watch = Distance(at(0), at(45), "com.watch.app", 13000.0)
        assertEquals(13500.0, sessionMeters(start, end, "com.bike.app", own + watch))
    }

    @Test fun distanceOutsideTheSessionDoesNotCount() {
        val after = Distance(end, end.plusSeconds(600), "com.bike.app", 2000.0)
        assertNull(sessionMeters(start, end, "com.bike.app", listOf(after)))
    }
}
