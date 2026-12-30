package app.brivel.app

import app.brivel.engine.pyRound
import kotlin.math.abs

// Tabla de formatos de Brivel (decisión 6 de Gabriel, 2026-12-09; R8 P12 y R7 P9 de la auditoría UX), con la ortografía
// de la RAE (2010): «6146 pasos», «12 500 pasos», «6 h 51 min», «4 min», «30 s», «kg» y «/100 m». Las tres plataformas
// pintan estos textos: ninguna pantalla formatea a mano (regla `formato-a-mano` de scripts/reglas.mjs).

/** Espacio fino que no se parte: separa los miles desde 10 000 (sin separador hasta 9999). */
const val THIN_SPACE = "\u202F"

/** Espacio que no se parte entre la cifra y su unidad: «51 min» no se separa al cambiar de línea (RAE). */
const val NBSP = "\u00A0"

/** Una cifra con su unidad, sin que se separen al cambiar de línea: «38,47 km», «140 ppm», «5:12 /km». */
fun unitText(value: String, unit: String): String = "$value$NBSP$unit"

/** Un entero con los miles de la RAE: 6146 → «6146», 12500 → «12 500». */
fun integerText(n: Long): String {
    val digits = abs(n).toString()
    val grouped = if (digits.length <= 4) digits else digits.reversed().chunked(3).joinToString(THIN_SPACE).reversed()
    return (if (n < 0) "-" else "") + grouped
}

/** Un número con coma decimal, sin ceros de más y con los miles de la RAE: 62.5 → «62,5», 12500.0 → «12 500». */
fun numberText(v: Double, decimals: Int = 2): String {
    val text = num(v, decimals)
    val whole = text.substringBefore(',')
    val sign = if (whole.startsWith("-")) "-" else ""
    return sign + integerText(whole.removePrefix("-").toLong()) + text.drop(whole.length)
}

/** Un tiempo en minutos enteros: «45 min», «2 h», «6 h 51 min». */
fun hoursMinutes(minutes: Int): String = when {
    minutes < 60 -> "$minutes${NBSP}min"
    minutes % 60 == 0 -> "${minutes / 60}${NBSP}h"
    else -> "${minutes / 60}${NBSP}h ${minutes % 60}${NBSP}min"
}

/** Las horas de sueño, siempre en horas y minutos: 6.85 → «6 h 51 min» (nunca «6,8 h» ni «6 h 51»). */
fun sleepText(hours: Double): String = hoursMinutes(pyRound(hours * 60))

/** La duración de un paso en minutos con decimales: 4 → «4 min», 0.5 → «30 s», 2.5 → «2 min 30 s». */
fun minutesText(minutes: Double): String {
    val total = pyRound(minutes * 60)
    return when {
        total < 60 -> "$total${NBSP}s"
        total % 60 == 0 -> "${total / 60}${NBSP}min"
        else -> "${total / 60}${NBSP}min ${total % 60}${NBSP}s"
    }
}

/** Una cantidad en segundos (series por tiempo): «30 s». */
fun secondsText(seconds: Int): String = "$seconds s"

/** El tiempo en cada zona de pulso: «Z2 30 min · Z3 12 min» (sin las zonas a 0). */
fun zoneMinutesText(zoneMinutes: List<Int>): String =
    zoneMinutes.mapIndexedNotNull { i, m -> if (m > 0) "Z${i + 1} $m min" else null }.joinToString(" · ")

// Métricas de Progreso: el valor con su unidad y tu rango habitual, ya escritos

/** Las que se apuntan a mano o salen de la fuerza: con un decimal también por encima de 20 (medio kilo cuenta). */
private fun oneDecimal(key: String) = key.startsWith("measure-") || key == "e1rm" || key == "best"

internal fun metricNumber(key: String, v: Double): String = when {
    key == "sleep" -> sleepText(v)
    oneDecimal(key) || v < 20 -> numberText(v, 1)
    else -> integerText(pyRound(v).toLong())
}

/** El paso de la cifra que se enseña (un minuto en el sueño, 0,1 o 1): con él se compara lo redondeado en «Tu rango». */
internal fun metricStep(key: String, v: Double): Double = when {
    key == "sleep" -> 1.0 / 60
    oneDecimal(key) || v < 20 -> 0.1
    else -> 1.0
}

/** El valor de una métrica con su unidad: «6 h 51 min», «6146», «58 ms», «76,5 kg»; «—» sin dato. */
fun metricValueText(key: String, unit: String, v: Double?): String {
    if (v == null) return "—"
    val text = metricNumber(key, v)
    return if (unit.isEmpty() || key == "sleep") text else "$text $unit"
}

/** Tu rango habitual: «6823–11 117», «6 h 12 min – 7 h 30 min», «-12 a 4»; null sin rango o si sus dos extremos se escriben igual. */
fun metricRangeText(key: String, low: Double?, high: Double?): String? {
    if (low == null || high == null) return null
    val lo = metricNumber(key, low)
    val hi = metricNumber(key, high)
    return when {
        lo == hi -> null
        low < 0 -> "$lo a $hi"
        listOf(lo, hi).any { ' ' in it || NBSP in it } -> "$lo – $hi"  // la raya corta va con espacios si los extremos los llevan (RAE)
        else -> "$lo–$hi"
    }
}

/** «1 serie», «3 series». */
fun seriesText(n: Int) = if (n == 1) "1 serie" else "$n series"
