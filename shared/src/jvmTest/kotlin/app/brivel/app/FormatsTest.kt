package app.brivel.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** La tabla de formatos (decisión 6 de Gabriel, 2026-12-09): «6146 pasos · 12 500 pasos · 6 h 51 min». */
class FormatsTest {
    private val t = THIN_SPACE

    /** Entre la cifra y su unidad, espacio que no se parte (NBSP); entre «h» y los minutos, uno normal. */
    private fun nb(text: String) = text.replace(Regex("""(\d) (h|min|s)\b"""), "$1$NBSP$2")

    @Test fun miles() {
        assertEquals("6146", integerText(6146))
        assertEquals("9999", integerText(9999))
        assertEquals("10${t}000", integerText(10000))
        assertEquals("12${t}500", integerText(12500))
        assertEquals("1${t}000${t}000", integerText(1_000_000))
        assertEquals("-12${t}500", integerText(-12500))
        assertEquals("12${t}500,5", numberText(12500.5))
        assertEquals("62,5", numberText(62.5))
        assertEquals("1000", numberText(1000.0))
    }

    @Test fun tiempos() {
        assertEquals(nb("6 h 51 min"), sleepText(6.85))
        assertEquals(nb("7 h"), sleepText(6.999))  // no «6 h 60 min»
        assertEquals(nb("45 min"), hoursMinutes(45))
        assertEquals(nb("4 h 45 min"), hoursMinutes(285))
        assertEquals(nb("4 min"), minutesText(4.0))
        assertEquals(nb("30 s"), minutesText(0.5))
        assertEquals(nb("1 min 40 s"), minutesText(100 / 60.0))
        assertEquals("Z2 30 min · Z4 5 min", zoneMinutesText(listOf(0, 30, 0, 5)))
    }

    @Test fun metricas() {
        assertEquals(nb("6 h 51 min"), metricValueText("sleep", "h", 6.85))
        assertEquals("12${t}500", metricValueText("steps", "", 12500.0))
        assertEquals("58 ms", metricValueText("hrv", "ms", 58.4))
        assertEquals("76,5 kg", metricValueText("measure-weight", "kg", 76.5))
        assertEquals("102,5 kg", metricValueText("e1rm", "kg", 102.5))
        assertEquals("—", metricValueText("hrv", "ms", null))
        assertEquals("6823–11${t}117", metricRangeText("steps", 6823.0, 11117.0))
        assertEquals(nb("6 h 12 min – 7 h 30 min"), metricRangeText("sleep", 6.2, 7.5))
        assertEquals("-12 a 4", metricRangeText("tsb", -12.0, 4.0))
        assertNull(metricRangeText("hrv", 58.2, 58.4))
        assertNull(metricRangeText("hrv", null, 58.4))
    }
}
