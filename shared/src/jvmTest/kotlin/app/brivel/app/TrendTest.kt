package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** «Tu tendencia» en las gráficas de salud (2026-12-01): media de 7 días y la frase frente a hace 4 semanas. */
class TrendTest {
    private val start = LocalDate(2026, 10, 1)
    private fun days(vararg v: Double) = v.mapIndexed { i, x -> Point(start.plusDays(i).toString(), x) }

    @Test fun aBadNightDoesNotSinkTheTrend() {
        val t = trendOf(days(7.0, 7.0, 7.0, 7.0, 7.0, 7.0, 3.5))
        assertEquals("2026-10-04", t.first().date)  // empieza con 4 días de datos
        assertEquals(6.5, t.last().value, 1e-9)  // la mala noche baja medio punto, no tres y medio
    }

    @Test fun missingDaysCountOnlyWhatThereIs() {
        val gaps = listOf(Point("2026-10-01", 6.0), Point("2026-10-03", 8.0), Point("2026-10-05", 7.0), Point("2026-10-07", 7.0))
        assertEquals(listOf(Point("2026-10-07", 7.0)), trendOf(gaps))
        assertEquals(emptyList(), trendOf(gaps.take(3)))
    }

    @Test fun periodsCountBackFromTheLastDay() {
        val all = days(*DoubleArray(90) { it.toDouble() })
        assertEquals(30, lastDays(all, 30).size)
        assertEquals("2026-12-23", lastDays(all, 7).first().date)  // el último es el 29-dic: 7 días con él
        assertEquals("6 oct", chartDate("2026-10-06"))
    }

    @Test fun sentenceAgainstFourWeeksAgo() {
        val sleep = days(*DoubleArray(35) { if (it < 14) 6.5 else 7.0 })
        val (text, good) = trendChange("sleep", "h", trendOf(sleep), true)!!
        assertEquals("Duermes 30 min más que hace 4 semanas" to true, text to good)
        val rest = days(*DoubleArray(35) { if (it < 14) 60.0 else 56.0 })
        assertEquals("4 ppm menos que hace 4 semanas" to true, trendChange("restingHR", "ppm", trendOf(rest), false))
        assertEquals("Igual que hace 4 semanas" to null, trendChange("hrv", "ms", trendOf(days(*DoubleArray(35) { 50.0 })), true))
        assertNull(trendChange("hrv", "ms", trendOf(days(*DoubleArray(20) { 50.0 })), true))  // sin 4 semanas de datos
    }
}
