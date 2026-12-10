package app.brivel.app

// Lo que antes calculaba cada plataforma por su cuenta y salía distinto en cada una: «Tu rango», el resumen en texto de
// cada gráfica, las barras de la semana y el tiempo en zonas (R7 P1, P3, P5, P7 y P8; decisión 8 del director: un solo
// `rangeState` para Hoy, los widgets y Progreso). Las tres plataformas solo pintan lo que sale de aquí.

import app.brivel.engine.fmt
import app.brivel.engine.plusDays
import app.brivel.engine.pyRound
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** La frase que explica la frescura donde salen las tres cifras de la carga (crítica de R8 a R7 P4). */
const val FRESHNESS_NOTE = "Frescura: tu carga menos tu fatiga."

/** Dónde cae tu tendencia frente a tu rango. NONE: todavía no hay rango (menos de 7 días con dato). */
enum class RangeState { NONE, IN, ABOVE, BELOW }

/**
 * La cifra de una métrica tal y como se enseña: redondeada por encima de 20, con un decimal por debajo, y sin ceros de
 * más en las medidas apuntadas a mano. «Tu rango» se decide con esta misma cifra, para que el número y la frase no se
 * contradigan (UX-R07-002: «69 min · Por debajo de tu rango (69–91)»).
 * shortcut: aquí vive la regla de redondeo de hoy; la tabla única de formatos (decisión 9) la sustituye en su tanda.
 */
fun metricNum(key: String, v: Double): String = when {
    key.startsWith("measure-") -> num(v, 1)
    abs(v) >= 20 -> pyRound(v).toString()
    else -> fmt(v, 1).replace('.', ',')
}

/** El paso de la cifra que se enseña: 1 por encima de 20 y 0,1 por debajo. Con él se compara lo redondeado. */
private fun step(key: String, v: Double): Double = if (!key.startsWith("measure-") && abs(v) >= 20) 1.0 else 0.1

internal fun Metric.unitSuffix(): String =
    if (unit.isEmpty()) "" else if (unit.startsWith("/") || unit == "%") unit else " $unit"

/** La cifra con su unidad: «52 ms», «38 /100», «16,2 %». */
fun Metric.valueWithUnit(v: Double): String = metricNum(key, v) + unitSuffix()

/**
 * «Tu rango» de una métrica, calculado una vez para las tres pantallas que lo enseñan (decisión 8 del director). Juzga
 * la tendencia de 7 días y no el dato de un día: con la media ± 1 DT, uno de cada tres días cae fuera por construcción
 * y 6 de 12 filas salían en aviso el mismo día (UX-R07-001). La banda gana un ancho mínimo (de 16,2 a 16,4 no es un
 * rango) y lo que no es ni bueno ni malo (peso, grasa, oxígeno, respiración) nunca se pinta de aviso.
 */
internal fun Metric.withRange(): Metric {
    val low = normalLow
    val high = normalHigh
    val judged = (trend.lastOrNull() ?: points.lastOrNull())?.value
    val note = trend.lastOrNull()?.let { t ->
        val last = points.last()
        val upTo = if (t.date != last.date) " hasta el ${shortDate(t.date)}" else ""
        "Media de 7 días$upTo · último dato, ${valueWithUnit(last.value)}"
    }
    val base = copy(judged = judged, valueText = judged?.let { metricNum(key, it) } ?: "—", valueNote = note)
    if (low == null || high == null || judged == null) return base
    val s = step(key, (low + high) / 2)
    val need = 4 * s  // cuatro pasos: una banda más estrecha no se distingue de una raya
    val mid = (low + high) / 2
    val lo = if (high - low >= need) low else mid - need / 2
    val hi = if (high - low >= need) high else mid + need / 2
    fun shown(v: Double) = pyRound(v / s) * s
    val state = when {
        shown(judged) > shown(hi) -> RangeState.ABOVE
        shown(judged) < shown(lo) -> RangeState.BELOW
        else -> RangeState.IN
    }
    val range = if (lo < 0) "${metricNum(key, lo)} a ${metricNum(key, hi)}" else "${metricNum(key, lo)}–${metricNum(key, hi)}"
    val bad = higherIsBetter != null && state != RangeState.IN && (state == RangeState.ABOVE) != (higherIsBetter == true)
    return base.copy(
        normalLow = lo, normalHigh = hi, rangeState = state,
        // «Tu rango» y nada más (R8 P4): antes convivían «tu rango habitual», «tu rango normal», «tu normal»…
        rangeText = when (state) {
            RangeState.IN -> "Dentro de tu rango ($range)"
            RangeState.ABOVE -> "Por encima de tu rango ($range)"
            RangeState.BELOW -> "Por debajo de tu rango ($range)"
            RangeState.NONE -> null
        },
        rangeTone = if (bad) Tone.CAUTION else Tone.OK,
    )
}

/** «en tu rango», «por encima de tu rango»: la línea de detalle de un widget de Hoy o de una tesela de Progreso. */
internal fun Metric.rangeShort(): String? = when (rangeState) {
    RangeState.IN -> "en tu rango"
    RangeState.ABOVE -> "por encima de tu rango"
    RangeState.BELOW -> "por debajo de tu rango"
    RangeState.NONE -> null
}

// ---------------------------------------------------------------- la gráfica de una métrica

/**
 * Una gráfica de tendencia lista para pintar y para leer en voz alta. `empty` no es null cuando no hay con qué dibujar,
 * y entonces dice qué hacer en vez de dejar la gráfica en blanco (UX-R07-018).
 */
@Serializable
data class ChartView(
    val points: List<Point>,
    val trend: List<Point>,
    val summary: String,  // el nombre de la gráfica para el lector de pantalla (R7 P3)
    val fromLabel: String,  // «4 nov · 48 ms»
    val toLabel: String,  // «3 dic · 52 ms»
    val empty: String? = null,
)

/** Periodos de las medidas apuntadas a mano: una medida al mes no tiene nada en 7 días (R7 P8). 0 = todo. */
val MEASURE_DAYS: List<Int> = listOf(30, 90, 0)
const val MEASURE_DEFAULT_DAYS = 30

/** El nombre del botón de un periodo: «30 días» o «Todo». */
fun chartPeriodLabel(days: Int): String = if (days <= 0) "Todo" else "$days días"

/** Los días sin dato dentro de la ventana, en tramos de dos días o más: «del 29 nov al 2 dic». */
private fun gapsOf(points: List<Point>): List<String> {
    val gaps = mutableListOf<String>()
    points.zipWithNext { a, b ->
        val from = LocalDate.parse(a.date).plusDays(1)
        val to = LocalDate.parse(b.date).plusDays(-1)
        if (to.toEpochDays() - from.toEpochDays() >= 1) {
            gaps += "del ${shortDate(from.toString())} al ${shortDate(to.toString())}"
        }
    }
    return gaps
}

/**
 * La ventana de una gráfica: los puntos del periodo, la tendencia solo en los días que tienen punto (recortarla por su
 * cuenta cerraba la app de Android, UX-R07-004) y el resumen que lee el lector de pantalla (UX-R07-006).
 */
fun chartView(m: Metric, days: Int): ChartView {
    val shown = if (days <= 0) m.points else lastDays(m.points, days)
    val dates = shown.mapTo(HashSet()) { it.date }
    val trend = m.trend.filter { it.date in dates }
    val period = if (days <= 0) "todo lo apuntado" else "últimos $days días"
    val label = { p: Point -> "${chartDate(p.date)} · ${m.valueWithUnit(p.value)}" }
    if (shown.size < 2) {
        val only = shown.lastOrNull() ?: m.points.lastOrNull()
        val empty = when {
            m.key.startsWith("measure-") && m.points.size <= 1 && only != null ->
                "Tu primera medida, el ${shortDate(only.date)}. Apunta otra dentro de unas semanas para ver cómo cambia."
            m.points.size > shown.size -> "Solo ${shown.size} ${if (shown.size == 1) "dato" else "datos"} en este periodo. Mira uno más largo."
            else -> "Hacen falta dos datos para dibujar una línea."
        }
        return ChartView(shown, trend, "${m.label}, $period: $empty", only?.let(label) ?: "", only?.let(label) ?: "", empty)
    }
    val judged = m.judged
    val parts = mutableListOf<String>()
    if (judged != null) parts += if (trend.size > 1) "tu tendencia, ${m.valueWithUnit(judged)}" else m.valueWithUnit(judged)
    when (m.rangeState) {
        RangeState.IN -> parts += "dentro de tu rango, de ${metricNum(m.key, m.normalLow!!)} a ${m.valueWithUnit(m.normalHigh!!)}"
        RangeState.ABOVE -> parts += "por encima de tu rango, de ${metricNum(m.key, m.normalLow!!)} a ${m.valueWithUnit(m.normalHigh!!)}"
        RangeState.BELOW -> parts += "por debajo de tu rango, de ${metricNum(m.key, m.normalLow!!)} a ${m.valueWithUnit(m.normalHigh!!)}"
        RangeState.NONE -> {}
    }
    m.change?.let { parts += it.lowercase() }
    parts += "${shown.size} ${if (shown.size == 1) "día" else "días"} con dato, del ${shortDate(shown.first().date)} al ${shortDate(shown.last().date)}"
    gapsOf(shown).takeIf { it.isNotEmpty() }?.let { parts += "sin datos ${it.joinToString(" y ")}" }
    return ChartView(shown, trend, "${m.label}, $period: ${parts.joinToString("; ")}.", label(shown.first()), label(shown.last()))
}

// ---------------------------------------------------------------- minutos por semana

/** Cómo quedó una semana: cumplida, por debajo o la que está en curso. Se distingue sin color (R7 P5). */
enum class WeekState { DONE, UNDER, CURRENT }

@Serializable
data class WeekBar(val date: String, val minutes: Int, val state: WeekState)

/**
 * «Minutos por semana» con fechas y una frase que ya contesta (R7 P5). Empieza en la primera semana con datos: antes,
 * quien acababa de conectar el reloj veía 11 semanas «a 0». `top` es la única escala, también en la web (UX-R07-008).
 */
@Serializable
data class WeeklyChart(
    val summary: String,
    val bars: List<WeekBar>,
    val top: Int,
    val target: Int,
    val labels: List<String>,  // el pie: la primera fecha, la del medio y «esta»
)

internal fun weeklyChart(weekly: List<Point>, target: Int, today: LocalDate): WeeklyChart {
    val first = weekly.indexOfFirst { it.value > 0 }
    val bars = (if (first < 0) emptyList() else weekly.drop(first)).map { p ->
        val minutes = pyRound(p.value)
        WeekBar(p.date, minutes, when {
            p.date == weekly.last().date && minutes < target -> WeekState.CURRENT
            minutes >= target -> WeekState.DONE
            else -> WeekState.UNDER
        })
    }
    val done = bars.count { it.state == WeekState.DONE }
    val left = 6 - (today.toEpochDays() - mondayOf(today).toEpochDays()).toInt()
    val now = bars.lastOrNull()?.minutes ?: 0
    val summary = if (bars.isEmpty()) "Aún no hay semanas con actividad. Saldrán al entrenar." else buildString {
        // Con una sola semana no hay nada que contar de «las últimas N»
        if (bars.size > 1) append("$done de las últimas ${bars.size} semanas llegan a los $target min que recomienda la OMS. ")
        append(if (now >= target) "Esta semana llevas $now min: ya la cumples."
        else if (left <= 0) "Esta semana llevas $now min y es el último día."
        else "Esta semana llevas $now min y quedan $left ${if (left == 1) "día" else "días"}.")
    }
    val labels = when {
        bars.isEmpty() -> emptyList()
        bars.size < 3 -> listOf(shortDate(bars.first().date), "", "esta")
        else -> listOf(shortDate(bars.first().date), shortDate(bars[bars.size / 2].date), "esta")
    }
    return WeeklyChart(summary, bars, maxOf(bars.maxOfOrNull { it.minutes } ?: 0, pyRound(target * 1.2)), target, labels)
}

// ---------------------------------------------------------------- tiempo en zonas

/** El nombre llano de cada zona de pulso. Las zonas 6 y 7 de intervals.icu se juntan en Z6 (R7 P7). */
val HR_ZONE_NAMES: Map<String, String> = OWN_ZONES + ("Z6" to "Máximo")

/** Una fila de «Tiempo en zonas»: se lee sin color y el lector la recorre fila a fila (UX-R07-011). */
@Serializable
data class ZoneRow(val zone: String, val label: String, val minutes: Int, val text: String, val top: Boolean)

/**
 * «Tiempo en zonas» como filas con su nombre llano y su cifra. Solo salen las zonas con minutos y la de más tiempo va
 * marcada: la barra sola no se leía (zonas vecinas a 1,18–1,63:1, y «Z7» se pintaba con el color de Z6).
 */
fun zoneRows(zoneMinutes: List<Int>): List<ZoneRow> {
    if (zoneMinutes.none { it > 0 }) return emptyList()
    val merged = IntArray(HR_ZONE_NAMES.size)
    zoneMinutes.forEachIndexed { i, m -> merged[minOf(i, merged.size - 1)] += m }
    val most = merged.max()
    return HR_ZONE_NAMES.keys.toList().mapIndexedNotNull { i, zone ->
        merged[i].takeIf { it > 0 }?.let { m ->
            ZoneRow(zone, "${HR_ZONE_NAMES.getValue(zone)} · $zone", m, "$m min", m == most)
        }
    }
}

/** El resumen de «Tiempo en zonas» para el lector de pantalla. */
fun zonesSummary(rows: List<ZoneRow>): String =
    if (rows.isEmpty()) "Sin tiempo en zonas" else "Tiempo en zonas: " + rows.joinToString("; ") { "${it.label}, ${it.text}" }
