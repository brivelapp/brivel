package app.brivel.app

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «Tu rango», los resúmenes para el lector y las gráficas de Progreso (R7 P1, P3, P5, P7, P8 y P10). */
class ChartsTest {
    private val day0 = LocalDate(2026, 9, 5)

    /** Una métrica como la monta buildProgress: media ± 1 DT de los últimos 60 días con dato y «Tu tendencia». */
    private fun metric(key: String, unit: String, better: Boolean?, values: List<Double>, from: Int = 0): Metric {
        val points = values.mapIndexed { i, v -> Point(day0.plusDays(from + i).toString(), v) }
        val recent = points.takeLast(60).map { it.value }
        val mean = recent.average()
        val sd = if (recent.size > 1) sqrt(recent.sumOf { (it - mean) * (it - mean) } / (recent.size - 1)) else 0.0
        val trend = trendOf(points)
        val change = trendChange(key, unit, trend, better)
        return Metric(key, key, unit, "", points, points.last().value,
            if (recent.size >= 7) mean - sd else null, if (recent.size >= 7) mean + sd else null, better,
            trend = trend, change = change?.first, changeGood = change?.second).withRange()
    }

    private fun hrv(n: Int = 90) = List(n) { 52.0 + 4 * sin(it / 3.0) }

    @Test fun `con una serie estable casi ningún día queda fuera de tu rango`() {
        val values = hrv()
        // Se juzga cada día como lo vería quien abre Progreso ese día: con la media ± 1 DT uno de cada tres caía fuera
        val out = (30 until values.size).count { d -> metric("hrv", "ms", true, values.take(d + 1)).rangeState != RangeState.IN }
        assertTrue(out * 10 < values.size - 30, "días fuera de tu rango: $out de ${values.size - 30}")
    }

    @Test fun `la frase usa las mismas cifras que se enseñan`() {
        // 69,4 se enseñaba «69» y el límite 69,49 también «69»: salía «69 min · Por debajo de tu rango (69–91)»
        val m = metric("deepSleep", "min", true, List(60) { 80.0 } + List(7) { 69.4 })
        assertEquals(RangeState.BELOW, m.rangeState)
        val text = assertNotNull(m.rangeText)
        assertTrue(text.startsWith("Por debajo de tu rango ("), text)
        val low = text.substringAfter("(").substringBefore("–")
        assertTrue(m.valueText.substringBefore(" ").toInt() < low.toInt(), "la cifra $low del texto no es mayor que ${m.valueText}")
    }

    @Test fun `lo que no es bueno ni malo nunca sale en aviso`() {
        val weight = metric("weight", "kg", null, List(60) { 74.0 } + List(7) { 71.0 })
        assertEquals(RangeState.BELOW, weight.rangeState)
        assertEquals(Tone.OK, weight.rangeTone)
        // La FC en reposo sí: más pulso en reposo es el lado malo
        val hr = metric("restingHR", "ppm", false, List(60) { 50.0 } + List(7) { 60.0 })
        assertEquals(Tone.CAUTION, hr.rangeTone)
        assertEquals(Tone.OK, metric("restingHR", "ppm", false, List(60) { 50.0 } + List(7) { 42.0 }).rangeTone)
    }

    @Test fun `la banda tiene un ancho mínimo`() {
        // 16,2–16,4 no es un rango: la grasa corporal se movía 0,2 puntos y toda tendencia lenta quedaba fuera
        val m = metric("bodyFat", "%", null, List(67) { 16.3 + (it % 2) * 0.1 })
        val width = m.normalHigh!! - m.normalLow!!
        assertTrue(width > 0.39, "ancho $width")
        assertEquals(RangeState.IN, m.rangeState)
    }

    @Test fun `la cifra grande es la tendencia y debajo va el último dato`() {
        val m = metric("hrv", "ms", true, hrv(40) + listOf(20.0))
        assertEquals("Media de 7 días · último dato, 20 ms", m.valueNote)
        assertTrue(m.judged!! > 30, "la cifra juzgada es la media, no la noche suelta: ${m.judged}")
    }

    @Test fun `la carga y la frescura no tienen tu rango`() {
        // «Carga acumulada · Dentro de tu rango habitual (37–38)» no significaba nada (UX-R07-019)
        val m = Metric("ctl", "Carga acumulada", "", "", listOf(Point("2026-12-01", 37.0)), 37.0, null, null, true).withRange()
        assertEquals(RangeState.NONE, m.rangeState)
        assertNull(m.rangeText)
    }

    @Test fun `el resumen de la gráfica dice la cifra, el rango, los días y los huecos`() {
        val values = hrv(30)
        val points = values.mapIndexed { i, v -> Point(day0.plusDays(i).toString(), v) } +
            Point(day0.plusDays(34).toString(), 51.0)  // vuelve tras 4 días sin reloj
        val m = metric("hrv", "ms", true, points.map { it.value }).copy(points = points, label = "VFC")
            .let { it.copy(trend = trendOf(points)) }.withRange()
        val view = chartView(m, 30)
        assertTrue(view.summary.startsWith("VFC, últimos 30 días:"), view.summary)
        assertTrue("tu rango" in view.summary, view.summary)
        assertTrue("días con dato" in view.summary, view.summary)
        assertTrue("sin datos del" in view.summary, view.summary)
        assertNull(view.empty)
        // La tendencia solo en días con punto: recortarla aparte cerraba la app de Android (UX-R07-004)
        assertTrue(view.trend.all { t -> view.points.any { it.date == t.date } })
        assertTrue(view.toLabel.endsWith(" ms"), view.toLabel)
    }

    @Test fun `con uno o ningún dato la gráfica dice qué hacer`() {
        val one = measureMetrics(listOf(BodyMeasure("2026-12-03", "weight", 72.0))).single()
        val view = chartView(one, 30)
        assertEquals("Tu primera medida, el 3 dic. Apunta otra dentro de unas semanas para ver cómo cambia.", view.empty)
        val old = measureMetrics(listOf(BodyMeasure("2026-01-03", "weight", 75.0), BodyMeasure("2026-12-03", "weight", 72.0)))
        assertTrue(chartView(old.single(), 30).empty!!.startsWith("Solo 1 dato"), chartView(old.single(), 30).empty!!)
        assertNull(chartView(old.single(), 0).empty)  // «Todo» sí tiene los dos
    }

    @Test fun `las medidas dicen cuánto has cambiado y desde cuándo`() {
        val m = measureMetrics(listOf(BodyMeasure("2026-11-06", "weight", 75.2), BodyMeasure("2026-12-03", "weight", 72.2))).single()
        assertEquals("−3 kg desde el 6 nov", m.change)
        assertNull(m.changeGood)  // subir o bajar de peso no es bueno ni malo por sí solo
        assertEquals(listOf("30 días", "90 días", "Todo"), MEASURE_DAYS.map { chartPeriodLabel(it) })
    }

    @Test fun `los minutos por semana empiezan en la primera semana con datos`() {
        val weekly = List(4) { Point(LocalDate(2026, 11, 2).plusDays(7 * it).toString(), 0.0) } +
            listOf(Point("2026-11-30", 180.0), Point("2026-12-07", 120.0))
        val chart = weeklyChart(weekly, 150, LocalDate(2026, 12, 11))  // viernes
        assertEquals(2, chart.bars.size)  // sin las 4 semanas «a 0» de antes de conectar el reloj
        assertEquals(WeekState.DONE, chart.bars.first().state)
        assertEquals(WeekState.CURRENT, chart.bars.last().state)
        assertEquals("1 de las últimas 2 semanas llegan a los 150 min que recomienda la OMS. " +
            "Esta semana llevas 120 min y quedan 2 días.", chart.summary)
        assertEquals(listOf("30 nov", "", "esta"), chart.labels)
        assertEquals(180, chart.top)  // max(valores, meta × 1,2): una sola escala, también en la web
        assertEquals(240, weeklyChart(weekly, 200, LocalDate(2026, 12, 11)).top)
    }

    @Test fun `el tiempo en zonas junta Z6 y Z7 y nombra cada zona`() {
        val rows = zoneRows(listOf(0, 12, 24, 0, 3, 2, 1))
        assertEquals(listOf("Cómodo · Z2", "Algo exigente · Z3", "Muy fuerte · Z5", "Máximo · Z6"), rows.map { it.label })
        assertEquals(3, rows.last().minutes)  // Z6 y Z7 juntas, en vez de pintar «Z7» con el color de Z6
        assertEquals("Algo exigente · Z3", rows.single { it.top }.label)
        assertTrue(zonesSummary(rows).startsWith("Tiempo en zonas: Cómodo · Z2, 12\u00A0min;"), zonesSummary(rows))
        assertEquals(emptyList(), zoneRows(listOf(0, 0, 0)))
    }
}
