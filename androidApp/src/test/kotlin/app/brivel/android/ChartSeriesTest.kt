package app.brivel.android

import app.brivel.app.Point
import app.brivel.app.lastDays
import app.brivel.app.trendOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** UX-R07-004: la app se cerraba al abrir una métrica de salud tras unos días sin datos del reloj. */
class ChartSeriesTest {
    @Test fun everyTrendDayHasItsPointAfterAGap() {
        val start = LocalDate(2026, 11, 1)
        // 20 días seguidos, 4 sin reloj y uno de vuelta: el último punto no tiene tendencia (menos de 4 en su semana)
        val points = (0 until 20).map { Point(start.plus(DatePeriod(days = it)).toString(), 50.0 + it % 3) } +
            Point(start.plus(DatePeriod(days = 24)).toString(), 52.0)
        val trend = trendOf(points)
        val window = lastDays(points, 7).map { it.date }.toSet()
        assertTrue(lastDays(trend, 7).any { it.date !in window })  // lo de antes: días de tendencia sin punto → se cerraba

        val (shown, line) = chartSeries(points, trend, 7)
        assertEquals(window, shown.map { it.date }.toSet())
        assertTrue(line.isNotEmpty() && line.all { it.date in window })
    }
}
