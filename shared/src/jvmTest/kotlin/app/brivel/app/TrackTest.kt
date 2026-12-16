package app.brivel.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// AC-3: el recorrido legible, con color y con cursor, calculado una vez en el núcleo para las tres apps.
class TrackTest {
    private val n = 300

    /** Una vuelta de unos 7 km a un lago, acelerando y subiendo el pulso: curvas, ritmos y pulsos distintos. */
    private fun lap(speed: (Int) -> Double = { 2.5 + 2.0 * it / n }, hr: (Int) -> Double = { 110.0 + 60.0 * it / n }) = ActivityDetail(
        seconds = List(n) { it * 10.0 },
        hr = List(n) { hr(it) }, speed = List(n) { speed(it) }, altitude = List(n) { 50.0 + 20 * sin(it / 30.0) },
        lat = List(n) { 38.5 + 0.01 * sin(2 * PI * it / n) },
        lon = List(n) { -0.1 + 0.0128 * cos(2 * PI * it / n) },
    )

    private val bounds = listOf(120.0, 135.0, 145.0, 155.0, 165.0)

    @Test
    fun `el recorrido trae inicio, fin, kilometros y escala`() {
        val v = trackView("running", lap(), 7000.0, bounds)!!
        assertEquals(1, v.markEvery)
        assertEquals((1..7).toList(), v.marks.map { it.km })  // 7 km: una marca por kilómetro entero
        assertTrue(v.marks.all { it.at.x in 0.0..1.0 && it.at.y in 0.0..1.0 })
        assertTrue(v.scaleLength in 0.01..0.3 * v.box.w, "la barra de escala cabe en el dibujo: ${v.scaleLength}")
        assertTrue(v.scaleLabel.endsWith("km") || v.scaleLabel.endsWith("m"))
        assertEquals(10, trackView("cycling", lap(), 80_000.0, bounds)!!.markEvery)
        assertEquals(5, trackView("cycling", lap(), 30_000.0, bounds)!!.markEvery)
        assertEquals(0, trackView("running", lap(), 800.0, bounds)!!.markEvery)  // menos de un kilómetro: sin marcas
    }

    @Test
    fun `el color por ritmo va de lento a rapido en cinco tramos y sale en pocas lineas`() {
        val v = trackView("running", lap(), 7000.0, bounds)!!
        val pace = v.colorings.single { it.key == "pace" }
        assertEquals("Ritmo", pace.label)
        assertEquals(listOf("Z1", "Z2", "Z3", "Z4", "Z5"), pace.legend.map { it.zone })
        assertTrue(pace.legend.first().text.startsWith("Más lento que"))
        assertTrue(pace.legend.last().text.startsWith("Más rápido que"))
        assertEquals("Z1", pace.runs.first().zone)  // sale despacio
        assertEquals("Z5", pace.runs.last().zone)  // y acaba rápido
        assertTrue(pace.runs.size <= 8, "una línea por cambio de color, no por punto: ${pace.runs.size}")
        // Sin huecos: cada trozo empieza donde acaba el anterior
        pace.runs.zipWithNext().forEach { (a, b) -> assertEquals(a.points.last(), b.points.first()) }
    }

    @Test
    fun `el color por pulso usa las zonas del usuario y solo dice las que aparecen`() {
        val hr = trackView("running", lap(), 7000.0, bounds)!!.colorings.single { it.key == "hr" }
        assertEquals(listOf("Z1", "Z2", "Z3", "Z4", "Z5", "Z6"), hr.legend.map { it.zone })  // de 120 a 170 pasa por las seis
        assertEquals("Z1", hr.runs.first().zone)
        assertEquals("Z6", hr.runs.last().zone)
        assertTrue(hr.legend.all { " · Z" in it.text })
        val calm = trackView("running", lap(hr = { 125.0 + 8.0 * it / n }), 7000.0, bounds)!!.colorings.single { it.key == "hr" }
        assertEquals(listOf("Z2"), calm.legend.map { it.zone })
        // Sin zonas (perfil sin hacer) se reparte por la propia actividad, con ppm en la leyenda
        val relative = trackView("running", lap(), 7000.0, emptyList())!!.colorings.single { it.key == "hr" }
        assertTrue(relative.legend.first().text.startsWith("Menos de") && relative.legend.first().text.endsWith("ppm"))
    }

    @Test
    fun `una serie que no cambia no se colorea y una ruta recta no ocupa un cuadrado entero`() {
        val flat = ActivityDetail(List(n) { it * 10.0 }, List(n) { 140.0 }, List(n) { 3.0 }, emptyList(), emptyList(),
            List(n) { 38.5 }, List(n) { -0.1 + 0.00003 * it })  // hacia el este, todo igual
        val v = trackView("running", flat, null, bounds)!!
        assertNull(v.colorings.firstOrNull { it.key == "pace" })  // el ritmo no cambia: nada que colorear
        assertEquals(listOf("Z3"), v.colorings.single().legend.map { it.zone })  // y el pulso, todo el rato en una zona
        assertEquals(0.4 * v.box.w, v.box.h, 1e-3)  // una banda baja
        assertTrue(v.box.h < v.box.w)
        assertNull(trackView("running", flat.copy(lat = emptyList(), lon = emptyList()), null, bounds))  // sin GPS no hay recorrido
    }

    @Test
    fun `el cursor lee kilometro, ritmo y pulso del punto, con el mismo orden que las graficas`() {
        val detail = lap()
        val rs = readings("running", detail, 7000.0, project(detail))
        assertEquals(n, rs.size)
        assertEquals(rs.map { it.x }.sorted(), rs.map { it.x })
        val last = rs.last()
        assertEquals("7,00 km", last.km)
        assertEquals("3:43\u00a0/km", last.speed)
        assertTrue(last.hr.endsWith("ppm") && last.altitude.endsWith("m"))
        assertTrue(last.label.startsWith("Tiempo 49:50, 7,00"), last.label)
        assertNotNull(last.at)
        assertEquals("0,00 km", rs.first().km)
        // Sin GPS, la distancia sale de sumar la velocidad y el cursor no tiene sitio en el recorrido
        val sinGps = readings("running", detail.copy(lat = emptyList(), lon = emptyList()), null, null)
        assertNull(sinGps.last().at)
        assertTrue(sinGps.last().km.isNotEmpty())
    }

    @Test
    fun `el resumen en texto dice el desnivel y las marcas`() {
        val loop = listOf(XY(0.5, 0.5), XY(0.9, 0.9), XY(0.5, 0.5))
        assertEquals("Recorrido de 6,00 km, con 120 m de desnivel, dibujado sin mapa. Sale y vuelve al mismo punto. Lleva el inicio, el fin y una marca cada 1 kilómetro.",
            trackSummary(loop, 6000.0, 120.0, 1))
        assertTrue(trackSummary(loop, 40_000.0, null, 5).endsWith("una marca cada 5 kilómetros."))
    }

    @Test
    fun `la pantalla de una actividad lleva el recorrido y las lecturas, y sin series no`() {
        val a = OwnActivity("own-x", "running", "2026-11-21T07:00:00", 3000.0, meters = 7000.0, ascent = 80.0)
        val s = activityScreen(a, lap(), null, bounds)
        assertNotNull(s.route)
        assertEquals(n, s.readings.size)
        assertTrue("km" in s.trackSummary && "80 m de desnivel" in s.trackSummary, s.trackSummary)
        val sin = activityScreen(a, null, null)
        assertNull(sin.route)
        assertTrue(sin.readings.isEmpty())
    }
}
