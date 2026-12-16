package app.brivel.app

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Los caminos de verdad de las pantallas de actividad, del recorrido y de la lectura de un registro: cada deporte, cada
// dato que puede faltar y los extremos (20 s, 6 h, más vueltas que el tope). Sin FIT escrito a mano: datos directos.
// En commonTest para que también corran en JavaScript (la web).

private fun own(sport: String = "running", seconds: Double = 1800.0, meters: Double? = 5000.0, avgHr: Double? = 150.0,
                maxHr: Double? = 170.0, ascent: Double? = 40.0, avgPower: Double? = null, laps: List<Lap> = emptyList(),
                zones: List<Double>? = null, power: Map<Int, Double> = emptyMap(), speed: Map<Int, Double> = emptyMap(),
                source: String = "fit") =
    OwnActivity("own-x", sport, "2024-11-08T07:30:00", seconds, meters, avgHr, maxHr, ascent, avgPower, zones, power, speed, laps, source)

private fun series(n: Int, f: (Int) -> Double?) = List(n) { f(it) }
private fun secs(n: Int) = List(n) { it.toDouble() }

/** Ruta recta al norte a 3 m/s, un punto por segundo, con pulso y altitud que varían. */
private fun straight(n: Int = 601, speed: (Int) -> Double? = { 2.0 + (it % 50) / 10.0 }, hr: (Int) -> Double? = { 120.0 + it % 60 }) =
    ActivityDetail(secs(n), series(n, hr), series(n, speed), series(n) { 100.0 + it % 17 },
        series(n) { 200.0 + it % 30 }, series(n) { 38.5 + it * 3 / 111195.0 }, series(n) { -0.1 })

/** Un lazo: sale y vuelve al mismo punto, de unos 6 km. */
private fun loop(n: Int = 721, radius: Double = 0.0095) = ActivityDetail(secs(n),
    series(n) { 130.0 + it % 40 }, series(n) { 2.0 + (it % 30) / 10.0 }, emptyList(), emptyList(),
    series(n) { 38.5 + radius * sin(2 * PI * it / (n - 1)) }, series(n) { -0.1 + radius * (1 - cos(2 * PI * it / (n - 1))) })

class ActivityPathsTest {
    @Test fun runWithEverything() {
        val laps = listOf(Lap(300.0, 1000.0, 150.0), Lap(310.0, 1000.0, null), Lap(100.0, null), Lap(100.0, 0.0, 140.0))
        val s = activityScreen(own(laps = laps, zones = listOf(60.0, 600.0, 900.0, 240.0, 0.0), speed = mapOf(60 to 3.2, 7200 to 2.0)),
            straight(), "Zapatillas", listOf(110.0, 130.0, 150.0, 170.0))
        assertEquals(listOf("Tiempo", "Distancia", "Ritmo medio", "Pulso medio", "Pulso máximo", "Desnivel"), s.stats.map { it.label })
        assertEquals(4, s.laps.size)
        assertTrue(s.laps[2].label.contains("sin pulso"))
        assertEquals("–", s.laps[2].distance)
        assertEquals("–", s.laps[3].pace)  // una vuelta de 0 m no tiene ritmo
        assertEquals("Zapatillas", s.gear)
        assertTrue(s.charts.map { it.label }.containsAll(listOf("Pulso", "Ritmo", "Altitud", "Potencia")))
        assertEquals(2, s.bests.size)
        assertEquals("El ritmo medio más rápido de esta actividad, por duración", s.bestsTitle)
        assertNotNull(s.route)
        assertTrue(s.readings.isNotEmpty())
        assertEquals("Importada de un archivo FIT", s.source)
    }

    @Test fun bareActivityHasNoOptionalStats() {
        val s = activityScreen(own(meters = null, avgHr = null, maxHr = null, ascent = null, source = "gps"), null, null)
        assertEquals(listOf("Tiempo"), s.stats.map { it.label })
        assertTrue(s.charts.isEmpty() && s.readings.isEmpty() && s.track.isEmpty() && s.zones.isEmpty())
        assertNull(s.route); assertNull(s.gear)
        assertEquals("Grabada con Brivel", s.source)
        assertEquals("", s.trackSummary)
    }

    @Test fun ascentZeroIsNotShown() =
        assertTrue(activityScreen(own(ascent = 0.0), null, null).stats.none { it.label == "Desnivel" })

    @Test fun cyclingWithPower() {
        val s = activityScreen(own("cycling", 3600.0, 30000.0, avgPower = 210.0, power = mapOf(5 to 700.0, 1200 to 250.0, 3600 to 200.0)),
            straight(), null)
        assertEquals("Velocidad media", s.stats.first { it.label.startsWith("Velocidad") }.label)
        assertTrue(s.stats.any { it.label == "Potencia media" })
        assertEquals(listOf("5 s", "20 min", "1 h").size, s.bests.size)
        assertEquals("La potencia media más alta de esta actividad, por duración", s.bestsTitle)
        assertTrue(s.charts.any { it.label == "Velocidad" })
        assertEquals("La velocidad media más alta de esta actividad, por duración", bestsTitle("cycling", false))
    }

    @Test fun swimmingPace() {
        val s = activityScreen(own("swimming_pool", 1800.0, 1500.0, avgHr = null, maxHr = null, ascent = null), null, null)
        assertTrue(s.stats.first { it.label == "Ritmo medio" }.value.contains("/100"))
        assertEquals("–", speedText("running", 0.0))
        assertTrue(speedText("cycling", 10.0).contains("km/h"))
    }

    @Test fun oneLapIsNotAList() {
        assertTrue(activityScreen(own(laps = listOf(Lap(1800.0, 5000.0, 150.0))), null, null).laps.isEmpty())
    }

    @Test fun veryShortAndVeryLong() {
        val short = activityScreen(own(seconds = 20.0, meters = 60.0, ascent = null), null, null)
        assertTrue(short.stats.first().value.isNotEmpty())
        val long = activityScreen(own("cycling", 6 * 3600.0, 150000.0, ascent = 1800.0), null, null)
        assertTrue(long.stats.any { it.label == "Distancia" && it.value.contains("150,0") })
        assertTrue(long.stats.any { it.label == "Desnivel" })
    }

    @Test fun flatSeriesIsSaidOnceAndNotDrawn() {
        val d = straight(speed = { 3.0 }, hr = { 140.0 })
        val s = activityScreen(own(), d, null)
        val hr = s.charts.first { it.label == "Pulso" }
        assertTrue(hr.constant!!.endsWith("todo el rato"))
        assertTrue(hr.lines.isEmpty())
        assertTrue(s.route?.colorings.orEmpty().isEmpty())  // no se colorea lo que no varía
    }

    @Test fun seriesWithGapsCutsTheLine() {
        val d = straight(n = 100, hr = { if (it in 40..59) null else 120.0 + it })
        val hr = activityScreen(own(), d, null).charts.first { it.label == "Pulso" }
        assertEquals(2, hr.lines.size)
    }

    @Test fun seriesWithOneKnownValueHasNoChart() {
        val d = straight(n = 50, hr = { if (it == 3) 150.0 else null })
        assertTrue(activityScreen(own(), d, null).charts.none { it.label == "Pulso" })
    }

    @Test fun zeroLengthSeriesHasNoLines() {
        val d = ActivityDetail(List(10) { 0.0 }, series(10) { 100.0 + it })
        assertTrue(activityScreen(own(), d, null).charts.none { it.label == "Pulso" })
    }

    @Test fun deviceActivities() {
        fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.filter { it.second != null }.associate { (k, v) ->
            k to if (v is String) JsonPrimitive(v) else JsonPrimitive(v as Number) })
        val full = obj("id" to "a1", "type" to "Ride", "moving_time" to 5400, "distance" to 40000, "average_heartrate" to 140,
            "max_heartrate" to 175, "total_elevation_gain" to 300, "average_watts" to 180, "start_date_local" to "2024-11-08T07:30:00")
        val s = deviceActivityScreen(full, "Bici", null)!!
        assertEquals(7, s.stats.size)
        assertEquals("De tu reloj, de Salud o de intervals.icu", s.source)
        assertEquals(false, s.deletable)
        val withIcu = obj("id" to "a2", "type" to "Swim", "moving_time" to 1200, "icu_average_watts" to 90, "start_date_local" to "2024-11-08")
        val w = deviceActivityScreen(withIcu, "Nado", "Garmin")!!
        assertEquals("Garmin", w.source)
        assertTrue(w.stats.any { it.label == "Potencia media" })
        assertTrue(!w.dateLabel.contains(","))  // sin hora si la fecha no la trae
        val bare = obj("id" to "a3", "type" to "Run", "moving_time" to 600, "max_heartrate" to 0, "total_elevation_gain" to 0, "average_watts" to 0)
        assertEquals(listOf("Tiempo"), deviceActivityScreen(bare, "Carrera", null)!!.stats.map { it.label })
        val zones = JsonObject(bare + mapOf("icu_hr_zone_times" to JsonArray(listOf(60, 120, 0).map { JsonPrimitive(it) })))
        assertEquals(listOf(1, 2, 0), deviceActivityScreen(zones, "Carrera", null)!!.zoneMinutes)
    }

    @Test fun deviceActivityRefusesWhatItCannotShow() {
        fun o(vararg p: Pair<String, Any>) = JsonObject(p.associate { (k, v) -> k to if (v is String) JsonPrimitive(v) else JsonPrimitive(v as Number) })
        assertNull(deviceActivityScreen(o("type" to "Run", "moving_time" to 600), "x", null))  // sin id
        assertNull(deviceActivityScreen(o("id" to "a", "type" to "Yoga", "moving_time" to 600), "x", null))  // deporte desconocido
        assertNull(deviceActivityScreen(o("id" to "a", "type" to "Run", "moving_time" to 0), "x", null))  // sin tiempo
        assertNull(deviceActivityScreen(o("id" to "a", "type" to "Run"), "x", null))
    }

    // ------------------------------------------------------------ buildActivity

    private fun samples(n: Int, step: Long = 1, dist: Boolean = false, hr: Boolean = true, power: Boolean = false, alt: Boolean = true) =
        List(n) { FitSample(1_000L + it * step, 38.5 + it * 3 * step / 111195.0, -0.1, if (alt) 100.0 + (it / 20) * 5 else null,
            if (hr) 140.0 + it % 10 else null, if (dist) it * 3.0 * step else null, null, if (power) 200.0 + it % 5 else null) }

    @Test fun buildFromSamplesOnly() {
        val file = FitFile("running", 0, null, null, null, null, null, null, samples(1500, hr = true), emptyList())
        val (a, d) = buildActivity(file, "2024-11-08T07:30:00", listOf(120.0, 140.0, 160.0, 175.0), "gpx")
        assertEquals(1499.0, a.seconds)
        assertNotNull(a.meters); assertNotNull(a.avgHr); assertNotNull(a.ascent)
        assertTrue(a.laps.isNotEmpty())  // vueltas automáticas cada km
        assertTrue(a.speed.isNotEmpty() && a.power.isEmpty())
        assertNotNull(a.zoneSeconds)
        assertNotNull(d)
    }

    @Test fun cyclingGetsPowerAndFiveKmLaps() {
        val file = FitFile("cycling", 0, null, null, null, null, null, null, samples(2500, dist = true, power = true), emptyList())
        val (a, _) = buildActivity(file, "2024-11-08T07:30:00", emptyList(), "fit")
        assertTrue(a.power.isNotEmpty() && a.speed.isEmpty())
        assertNotNull(a.avgPower)
        assertTrue(a.laps.all { (it.meters ?: 0.0) <= 5100.0 })
    }

    @Test fun moreLapsThanTheCapAreCut() {
        val laps = List(45) { FitLap(60.0, 200.0, 140.0, null) }
        val (a, _) = buildActivity(FitFile("running", 0, 2700.0, 9000.0, 140.0, 170.0, null, 10.0, samples(5), laps), "2024-11-08T07:30:00", emptyList(), "fit")
        assertEquals(30, a.laps.size)
        assertEquals(60.0, a.laps.first().seconds)
    }

    @Test fun noSamplesAndNoDurationIsRefused() {
        val failed = runCatching { buildActivity(FitFile("running", 0, null, null, null, null, null, null, emptyList(), emptyList()), "x", emptyList(), "fit") }
        assertTrue(failed.isFailure)
    }

    @Test fun pausesAndBareSamples() {
        val s = listOf(FitSample(0, hr = 100.0), FitSample(5, hr = 110.0), FitSample(600), FitSample(605, hr = 120.0))
        val (a, d) = buildActivity(FitFile("walking", 0, null, null, null, null, null, null, s, emptyList()), "2024-11-08T07:30:00", listOf(110.0), "fit")
        assertEquals(10.0, a.seconds)  // la pausa de 595 s no cuenta
        assertNull(a.meters); assertNull(a.ascent); assertTrue(a.laps.isEmpty())
        assertNotNull(d)
        assertNull(buildActivity(FitFile("walking", 0, 30.0, null, null, null, null, null, listOf(FitSample(0)), emptyList()), "x", emptyList(), "fit").second)
        assertNull(buildActivity(FitFile("walking", 0, 30.0, null, null, null, null, null, listOf(FitSample(7), FitSample(7)), emptyList()), "x", emptyList(), "fit").second)
    }

    // ------------------------------------------------------------ Track

    @Test fun eastWestRouteIsWideNorthSouthIsSquare() {
        val east = straight().copy(lat = series(601) { 38.5 }, lon = series(601) { -0.1 + it * 3 / 87000.0 })
        val v = trackView("running", east, 1800.0, emptyList())!!
        assertTrue(v.box.h < v.box.w)
        val north = trackView("running", straight(), 1800.0, emptyList())!!
        assertEquals(north.box.w, north.box.h)
        assertEquals(1, v.markEvery)
        assertEquals(1, v.marks.size)  // 1,8 km
        assertTrue(v.scaleLabel.isNotEmpty())
    }

    @Test fun loopComesBack() {
        val d = loop()
        val s = activityScreen(own(meters = 6000.0), d, null)
        assertTrue(s.trackSummary.contains("Sale y vuelve al mismo punto"))
        assertTrue(s.trackSummary.contains("una marca cada 1 kilómetro"))
        assertEquals(6, s.route!!.marks.size)
        assertEquals(s.route!!.start.x, s.route!!.end.x)
    }

    @Test fun tooFewPointsHasNoRoute() {
        assertNull(trackView("running", ActivityDetail(listOf(0.0, 1.0), lat = listOf(38.5, null), lon = listOf(-0.1, -0.1)), 10.0, emptyList()))
        assertNull(trackView("running", ActivityDetail(listOf(0.0, 1.0), lat = listOf(38.5, 38.5), lon = listOf(-0.1, -0.1)), 10.0, emptyList()))  // sin extensión
        assertNull(trackView("running", ActivityDetail(listOf(0.0, 1.0)), 10.0, emptyList()))
        assertEquals("", trackSummary(listOf(XY(0.0, 0.0)), 10.0))
    }

    @Test fun markSpacingGrowsWithDistance() {
        assertEquals(5, trackView("cycling", loop(), 30_000.0, emptyList())!!.markEvery)
        assertEquals(10, trackView("cycling", loop(), 120_000.0, emptyList())!!.markEvery)
        assertEquals(0, trackView("running", loop(), 400.0, emptyList())!!.markEvery)  // ni un kilómetro: sin marcas
        assertTrue(trackSummary(listOf(XY(0.0, 0.0), XY(1.0, 1.0)), 120_000.0, 12.0, 10).contains("una marca cada 10 kilómetros"))
    }

    @Test fun coloringByUserZonesOrByOwnPercentiles() {
        val zones = trackView("running", loop(), 6000.0, listOf(120.0, 130.0, 150.0, 160.0, 175.0))!!
        val hr = zones.colorings.first { it.key == "hr" }
        assertTrue(hr.legend.all { it.text.contains("·") })
        val own = trackView("running", loop(), 6000.0, emptyList())!!
        assertEquals(5, own.colorings.first { it.key == "hr" }.legend.size)
        assertTrue(own.colorings.first { it.key == "hr" }.legend.first().text.startsWith("Menos de"))
        val pace = own.colorings.first { it.key == "pace" }
        assertTrue(pace.legend.first().text.startsWith("Más lento que"))
        val bike = trackView("cycling", loop(), 6000.0, emptyList())!!
        assertEquals("Velocidad", bike.colorings.first { it.key == "pace" }.label)
    }

    @Test fun fewPointsOrMissingSeriesAreNotColored() {
        val short = loop(8, 0.0005)
        assertTrue(trackView("running", short, 100.0, emptyList())!!.colorings.isEmpty())
        val noHr = loop().copy(hr = emptyList(), speed = emptyList())
        assertTrue(trackView("running", noHr, 6000.0, listOf(1.0, 2.0, 3.0, 4.0, 5.0))!!.colorings.isEmpty())
        val unknownHr = loop().copy(hr = series(721) { null })
        assertTrue(trackView("running", unknownHr, 6000.0, listOf(1.0, 2.0, 3.0, 4.0, 5.0))!!.colorings.none { it.key == "hr" })
    }

    @Test fun distancesFromSpeedWhenThereIsNoGps() {
        val d = ActivityDetail(List(5) { it * 10.0 }, speed = series(5) { 2.0 })
        val dist = distances(d, 100.0)
        assertEquals(100.0, dist.last()!!, 0.001)  // se ajusta al total del archivo
        assertEquals(List(3) { null }, distances(ActivityDetail(secs(3)), null))
        assertEquals(80.0, distances(d, null).last()!!, 0.001)
        assertEquals(80.0, distances(d, 0.0).last()!!, 0.001)
    }

    @Test fun readingsSayWhatTheyHave() {
        assertTrue(readings("running", ActivityDetail(emptyList()), null, null).isEmpty())
        val d = ActivityDetail(listOf(0.0, 10.0, 20.0), hr = listOf(null, 140.0, null), speed = listOf(null, 0.0, null), altitude = listOf(null, null, 12.0))
        val r = readings("running", d, null, null)
        assertEquals(2, r.size)  // el primero no dice nada
        assertTrue(r[0].label.contains("ppm") && r[0].speed == "")
        assertTrue(r[1].altitude.contains("12"))
    }
}
