package app.brivel.app

import kotlinx.datetime.LocalDate
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Archivos de actividad corrompidos o hechos a mala idea (2026-12-30): se importan o se rechazan en llano y a tiempo, y
 * después todas las pantallas se abren. Nada de lo que traiga un archivo puede colgar ni cerrar la app.
 */
class ArchivosHostilesTest {
    private val today = LocalDate(2026, 11, 21)
    private val fit = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "web/e2e/fixtures/salida.fit") }.first { it.exists() }.readBytes()

    private fun gpx(points: String, type: String = "running") = """<?xml version="1.0"?><gpx version="1.1"><trk><type>$type</type><trkseg>$points</trkseg></trk></gpx>"""
    private fun punto(time: String, lat: String = "38.5", lon: String = "-0.1", extra: String = "<ele>5</ele>") = """<trkpt lat="$lat" lon="$lon"><time>$time</time>$extra</trkpt>"""
    private val salida = gpx((0..300).joinToString("") { punto("2026-11-20T08:%02d:%02dZ".format(it / 60, it % 60), "${38.5 + it * 3e-5}", extra = "<ele>${it % 9}</ele><hr>${120 + it % 40}</hr>") })
    private val tcx = """<TrainingCenterDatabase><Activities><Activity Sport="Biking"><Id>2026-11-20T08:00:00Z</Id><Lap><TotalTimeSeconds>300</TotalTimeSeconds><DistanceMeters>2400</DistanceMeters><Track>""" +
        (0..300 step 5).joinToString("") { "<Trackpoint><Time>2026-11-20T08:%02d:%02dZ</Time><DistanceMeters>${it * 8}</DistanceMeters><HeartRateBpm><Value>${120 + it % 40}</Value></HeartRateBpm></Trackpoint>".format(it / 60, it % 60) } +
        "</Track></Lap></Activity></Activities></TrainingCenterDatabase>"

    /** Importa y abre todo lo que enseña una actividad. Un rechazo es un IllegalArgumentException con un texto para el usuario. */
    private fun probar(bytes: ByteArray): Boolean {
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60, "SAT" to 90)))
        app.setGoal(GoalKind.FITNESS)
        val id = try { app.addRead(readActivity(bytes)) } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.first().isUpperCase() && "Exception" !in e.message!!, "texto para el usuario: ${e.message}")
            return false
        }
        app.activity(id); app.activities(); app.todayScreen(); app.progress(); app.month(2026, 11); app.gear(); app.exportJson()
        assertEquals(1, app.data.activities.size)
        val a = app.data.activities.single()
        assertTrue(a.start.take(10) in "1990-01-01"..today.toString(), "fecha: ${a.start}")
        return true
    }

    private val hilo = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    private fun aTiempo(que: String, bytes: ByteArray, segundos: Long = 5): Boolean {
        val f = hilo.submit<Boolean> { probar(bytes) }
        return try { f.get(segundos, TimeUnit.SECONDS) } catch (_: TimeoutException) { f.cancel(true); fail("$que: sigue tras $segundos s") }
        catch (e: ExecutionException) { fail("$que: ${e.cause}", e.cause) }
    }

    @Test fun `los tres formatos buenos se importan`() {
        assertTrue(aTiempo("fit", fit)); assertTrue(aTiempo("gpx", salida.encodeToByteArray())); assertTrue(aTiempo("tcx", tcx.encodeToByteArray()))
    }

    @Test fun `miles de archivos corrompidos al azar`() {
        val azar = Random(20261230)
        for ((nombre, base) in listOf("fit" to fit, "gpx" to salida.encodeToByteArray(), "tcx" to tcx.encodeToByteArray())) repeat(400) { n ->
            val b = base.copyOf(if (azar.nextInt(4) == 0) azar.nextInt(base.size) else base.size)
            repeat(1 shl azar.nextInt(8)) { if (b.isNotEmpty()) b[azar.nextInt(b.size)] = azar.nextInt(256).toByte() }
            aTiempo("$nombre nº $n", b)
        }
    }

    @Test fun `etiquetas sin cerrar y repetidas a millones no cuelgan`() {
        val mega = 2_000_000
        fun llena(s: String) = s.repeat(mega / s.length)
        for (relleno in listOf("<trkpt ", "<trkpt>", "<trkpt lat=\"1\" lon=\"1\"><time>", "<trkpt lat=\"", "<a:", "<time", "<time> ", "<", " "))
            aTiempo("gpx con «$relleno»", gpx(llena(relleno)).encodeToByteArray())
        for (relleno in listOf("<Trackpoint>", "<Lap>", "<Track>", "<Activity Sport=\"", "<Activity ", "<Id>", "<HeartRateBpm>"))
            aTiempo("tcx con «$relleno»", "<TrainingCenterDatabase>${llena(relleno)}".encodeToByteArray())
        aTiempo("fit sin campos", fit.copyOf(12) + byteArrayOf(0x40, 0, 0, 20, 0, 0) + ByteArray(20_000_000))
    }

    @Test fun `fechas, coordenadas y cifras imposibles`() {
        for ((que, xml) in mapOf(
            "año 1" to gpx(punto("0001-01-01T00:00:00Z") + punto("0001-01-01T00:10:00Z")),
            "año negativo" to gpx(punto("-0100-01-01T00:00:00Z") + punto("-0100-01-01T00:10:00Z")),
            "año 10000" to gpx(punto("+10000-01-01T00:00:00Z") + punto("+10000-01-01T00:10:00Z")),
            "año enorme" to gpx(punto("+999999999-01-01T00:00:00Z") + punto("+999999999-01-01T00:10:00Z")),
            "56 años seguidos" to gpx(punto("1970-01-01T00:00:00Z") + punto("2026-11-20T08:00:00Z")),
            "un mes seguido" to gpx(punto("2026-10-20T08:00:00Z") + punto("2026-11-20T08:00:00Z", "39.5")),
            "un solo punto" to gpx(punto("2026-11-20T08:00:00Z")),
            "todos a la vez" to gpx(punto("2026-11-20T08:00:00Z").repeat(500)),
            "sin moverse" to gpx((0..59).joinToString("") { punto("2026-11-20T08:00:%02dZ".format(it)) }),
            "saltos por el mundo" to gpx((0..59).joinToString("") { punto("2026-11-20T08:00:%02dZ".format(it), if (it % 2 == 0) "89" else "-89", if (it % 3 == 0) "179" else "-179") }),
            "cifras enormes" to gpx((0..59).joinToString("") { punto("2026-11-20T08:00:%02dZ".format(it), "38.5", "-0.1", "<ele>1e308</ele><hr>1e300</hr><power>-1e300</power>") }),
            "no son números" to gpx((0..59).joinToString("") { punto("2026-11-20T08:00:%02dZ".format(it), "NaN", "Infinity", "<ele>NaN</ele><hr>-5</hr>") }),
            "entidades anidadas" to "<!DOCTYPE x [<!ENTITY a \"aaaa\"><!ENTITY b \"&a;&a;\">]>" + gpx(punto("2026-11-20T08:00:00Z", extra = "<ele>&b;</ele>")),
        )) aTiempo(que, xml.encodeToByteArray())
    }
}
