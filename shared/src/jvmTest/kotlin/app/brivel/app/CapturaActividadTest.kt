package app.brivel.app

import kotlinx.datetime.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * El TCX de ejemplo que iOS importa con `-activity YES` para la captura del detalle (ActivitiesView.swift `sample`).
 * Se copia aquí porque en Swift no lo prueba nadie: si deja de importarse, la captura sale con la lista y no se ve.
 * shortcut: la cadena está duplicada a mano; si alguien cambia el TCX de Swift, esta prueba no se entera. Unificarlas
 * cuando el ejemplo tenga que cambiar.
 */
private fun sampleTcx(): String {
    val laps = (0 until 3).joinToString("") { l ->
        val points = (0 until 60).joinToString("") { i ->
            val t = l * 300 + i * 5
            val ang = t.toDouble() / 900 * 2 * PI
            val time = "2026-11-16T07:%02d:%02dZ".format(t / 60, t % 60)
            "<Trackpoint><Time>$time</Time><Position><LatitudeDegrees>${38.6 + 0.01 * sin(ang)}</LatitudeDegrees>" +
                "<LongitudeDegrees>${-0.1 + 0.01 * cos(ang)}</LongitudeDegrees></Position>" +
                "<AltitudeMeters>${100 + 10 * sin(ang * 2)}</AltitudeMeters><DistanceMeters>${t.toDouble() * 8}</DistanceMeters>" +
                "<HeartRateBpm><Value>${120 + t / 10 + i % 7}</Value></HeartRateBpm></Trackpoint>"
        }
        "<Lap StartTime=\"2026-11-16T07:00:00Z\"><TotalTimeSeconds>300</TotalTimeSeconds><DistanceMeters>2400</DistanceMeters>" +
            "<AverageHeartRateBpm><Value>${130 + l * 15}</Value></AverageHeartRateBpm><Track>$points</Track></Lap>"
    }
    return "<?xml version=\"1.0\"?><TrainingCenterDatabase><Activities><Activity Sport=\"Biking\">" +
        "<Id>2026-11-16T07:00:00Z</Id>$laps</Activity></Activities></TrainingCenterDatabase>"
}

class CapturaActividadTest {
    @Test
    fun `el TCX de ejemplo de la captura de iOS se importa y abre su detalle`() {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { LocalDate(2026, 11, 16) })
        app.saveProfile(UserProfile(birthYear = 1990, cardio = listOf("running", "cycling")))
        val id = app.importFit(sampleTcx().encodeToByteArray())
        assertTrue(app.activities().isNotEmpty(), "sin actividades tras importar")
        val screen = app.activity(id)!!
        println("detalle: ${screen.title} · lecturas=${screen.readings.size} · vueltas=${screen.laps.size} · recorrido=${screen.route != null}")
        assertTrue(screen.laps.size >= 3, "el detalle debería traer las 3 vueltas, trae ${screen.laps.size}")
        assertTrue(screen.route != null, "el detalle debería traer el recorrido")
    }
}
