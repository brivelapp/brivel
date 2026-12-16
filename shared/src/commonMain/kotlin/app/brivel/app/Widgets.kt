package app.brivel.app

import app.brivel.engine.fmt
import app.brivel.engine.pyRound
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

// Hoy a gusto de cada uno (decidido por Gabriel el 2026-11-23): la sesión de hoy va siempre fija arriba y, debajo,
// widgets que se añaden, se quitan, se ordenan y son medios (dos por fila) o anchos. El orden es de cada dispositivo:
// se guarda fuera de AppData y no se sincroniza (el ordenador tiene sitio para más).

/** Un widget puesto en Hoy: cuál y si ocupa toda la fila. */
@Serializable
data class WidgetSlot(val key: String, val wide: Boolean)

/**
 * Lo que enseña un widget. `week` lo pinta cada app con lo de TodayScreen (los puntos de la semana); los demás, con estos
 * textos. Sin datos, `value` es null y `empty` dice cómo tenerlos. `target`: la dirección que abre al tocarlo (R3a P2).
 */
@Serializable
data class WidgetView(
    val key: String,
    val title: String,
    val wide: Boolean,
    val value: String? = null,  // «6 h 40 min», «58», «9640», «12 500» (Formats.kt)
    val unit: String = "",
    val detail: String? = null,  // «en tu rango», «en 26 días»
    val empty: String? = null,  // «Conecta Health Connect o tu reloj»
    // Adónde lleva tocarlo, como dirección de la web (src/ruta.ts) que las apps traducen a su pantalla (R3a P2, R4 P-11,
    // regla K9 de R2: se abre en su sección y el atrás vuelve aquí). Sin datos, a la conexión que los trae
    val target: String? = null,
)

/** Un widget del catálogo, para la lista de «Añadir a Hoy». */
@Serializable
data class WidgetChoice(val key: String, val title: String, val description: String, val inUse: Boolean)

/** Catálogo: clave, título y para qué sirve. El orden es el de la lista de «Añadir». */
val WIDGETS: List<Triple<String, String, String>> = listOf(
    Triple("week", "Esta semana", "Minutos de cardio y días de fuerza"),
    Triple("sleep", "Sueño", "Horas de anoche frente a tu rango"),
    Triple("hrv", "Variabilidad del pulso", "Frente a tu rango"),
    Triple("restingHR", "Pulso en reposo", "Frente a tu rango"),
    Triple("steps", "Pasos de ayer", "Los de un día completo"),
    Triple("nextRace", "Próxima carrera", "Cuántos días faltan"),
    Triple("badge", "Medalla más cerca", "La que tienes más a mano"),
    Triple("weight", "Peso", "El último que apuntaste o que dio tu báscula"),
    Triple("form", "Frescura", "Carga acumulada menos el cansancio de estos días, de intervals.icu"),
)
private val WIDGET_KEYS = WIDGETS.map { it.first }.toSet()

/**
 * Progreso: los cuatro de arriba los elige cada uno (decidido el 2026-11-23); el resto de Progreso va debajo en
 * tarjetas. Mismos textos que los widgets de Hoy, más los que solo tienen sentido aquí.
 */
val PROGRESS_TILES: List<Triple<String, String, String>> = listOf(
    Triple("sleep", "Sueño", "Horas de anoche frente a tu rango"),
    Triple("activity", "Actividad", "Minutos de cardio esta semana"),
    Triple("weight", "Peso", "El último que apuntaste o que dio tu báscula"),
    Triple("medals", "Medallas", "Tu nivel y lo que falta para el siguiente"),
    Triple("hrv", "Variabilidad del pulso", "Frente a tu rango"),
    Triple("restingHR", "Pulso en reposo", "Frente a tu rango"),
    Triple("vo2max", "Capacidad aeróbica", "La que estima tu reloj"),
    Triple("steps", "Pasos de ayer", "Los de un día completo"),
    Triple("form", "Frescura", "Carga acumulada menos el cansancio de estos días, de intervals.icu"),
    Triple("waist", "Cintura", "La última que apuntaste"),
)
const val TILE_COUNT = 4
val DEFAULT_TILES = PROGRESS_TILES.take(TILE_COUNT).map { it.first }
internal val TITLES = (WIDGETS + PROGRESS_TILES).associate { it.first to it.second }

/** Los cuatro de Progreso: cuatro claves distintas del catálogo; si no, los de serie. */
internal fun cleanTiles(keys: List<String>): List<String> {
    val valid = keys.filter { k -> PROGRESS_TILES.any { it.first == k } }.distinct()
    return if (valid.size == TILE_COUNT) valid else DEFAULT_TILES
}

/**
 * Lo que trae Hoy de serie: la semana. Las tres preguntas de «¿Cómo estás hoy?» viven en la tarjeta «Tu cuerpo hoy» desde
 * T3 (R3a P1, opción B), así que ya no son widget: quien lo tenía puesto lo pierde sin más (cleanSlots).
 */
val DEFAULT_WIDGETS = listOf(WidgetSlot("week", true))

/** Quita claves que ya no existen (una versión vieja) y repetidas: lo guardado nunca rompe Hoy. */
internal fun cleanSlots(slots: List<WidgetSlot>): List<WidgetSlot> =
    slots.filter { it.key in WIDGET_KEYS }.distinctBy { it.key }

internal fun addSlot(slots: List<WidgetSlot>, key: String, wide: Boolean): List<WidgetSlot> {
    requireInternal(key in WIDGET_KEYS) { "No existe el widget $key" }
    return if (slots.any { it.key == key }) slots else slots + WidgetSlot(key, wide)
}

internal fun moveSlot(slots: List<WidgetSlot>, key: String, to: Int): List<WidgetSlot> {
    val slot = slots.firstOrNull { it.key == key } ?: return slots
    val rest = slots - slot
    return rest.toMutableList().apply { add(to.coerceIn(0, rest.size), slot) }
}

// «Editar Hoy» (d2, decisión 2 de Gabriel, 2026-12-09): un solo modo para ordenar, cambiar el tamaño y quitar, que
// sustituye a «Ordenar los widgets». Los textos son de las tres plataformas; el orden sigue siendo de cada dispositivo.
const val EDIT_TODAY_ENTER = "Editar"
const val EDIT_TODAY_DONE = "Listo"
const val EDIT_TODAY_OPENED = "Modo de edición abierto. Cada widget se puede arrastrar, subir, bajar, cambiar de tamaño o quitar."
const val EDIT_TODAY_CLOSED = "Modo de edición cerrado"
const val WIDGET_REMOVE = "Quitar de Hoy"
const val WIDGET_MOVE_CANCELLED = "Movimiento cancelado"

/** Lo que se anuncia al mover un widget, por arrastre o con los botones: «Sueño, ahora 2.º de 4» (posición en la lista, no en la rejilla). */
fun widgetPositionText(title: String, index: Int, count: Int): String = "$title, ahora ${index + 1}.º de $count"

/** Lo que se anuncia al coger un widget con el teclado. */
fun widgetPickedText(title: String, index: Int, count: Int): String =
    "$title cogido, ${index + 1}.º de $count. Mueve con las flechas, suelta con espacio, cancela con escape."

/** Dónde queda `key` si se pone en `to` (como moveSlot): su posición final, 0 es la primera. */
internal fun slotIndexAfterMove(slots: List<WidgetSlot>, key: String, to: Int): Int =
    if (slots.none { it.key == key }) -1 else to.coerceIn(0, slots.size - 1)

/** Los widgets de Hoy con sus datos de hoy. */
/** `progress`: Progreso ya calculado, si lo hay (BrivelApp lo guarda); si no, se calcula solo si algún widget lo necesita. */
/** `connect`: la dirección de la conexión que trae los datos del reloj en esta plataforma (BrivelApp.connectRoute). */
internal fun widgetViews(slots: List<WidgetSlot>, data: AppData, today: LocalDate,
                         progress: () -> ProgressScreen = { buildProgress(data, today) }, connect: String = CONNECT_ROUTE,
                         noWatch: String = CONNECT_EMPTY_ANDROID): List<WidgetView> =
    slotViews(cleanSlots(slots), data, today, progress, connect, noWatch)

internal fun tileViews(keys: List<String>, data: AppData, today: LocalDate,
                       progress: () -> ProgressScreen = { buildProgress(data, today) }, connect: String = CONNECT_ROUTE,
                         noWatch: String = CONNECT_EMPTY_ANDROID): List<WidgetView> =
    slotViews(cleanTiles(keys).map { WidgetSlot(it, false) }, data, today, progress, connect, noWatch)

/** La conexión de los datos del reloj en las apps: Health Connect en Android y Apple Salud en iOS (R2 §4). */
const val CONNECT_ROUTE = "/perfil/ajustes/salud"

/** Adónde lleva cada widget con datos (R2 §4, «Destino de cada widget»); sin datos, a la conexión que los trae. */
private fun widgetTarget(key: String, today: LocalDate, hasValue: Boolean, connect: String): String? = when (key) {
    "week" -> "/calendario/$today"
    "sleep", "hrv", "restingHR", "steps" -> if (hasValue) "/progreso/cuerpo/$key" else connect
    "vo2max" -> if (hasValue) "/progreso/carga" else connect
    "form" -> if (hasValue) "/progreso/carga" else "/perfil/ajustes/intervals"
    "weight", "waist" -> "/progreso/medidas"
    "nextRace" -> "/perfil/objetivo"
    "badge", "medals" -> "/progreso/medallas"
    "activity" -> if (hasValue) null else connect  // shortcut: «Minutos por semana» aún no tiene dirección; con R5 M2, /progreso/semanal
    else -> null
}

private fun slotViews(slots: List<WidgetSlot>, data: AppData, today: LocalDate, build: () -> ProgressScreen,
                      connect: String, noWatch: String): List<WidgetView> {
    val progress by lazy(build)
    fun metric(key: String) = progress.metrics.firstOrNull { it.key == key }
    // «en tu rango» sale del mismo rangeState que Progreso, así que el widget y la fila no pueden decir cosas
    // distintas del mismo dato (decisión 8 del director; antes aquí se juzgaba el dato de un día)
    fun normal(m: Metric): String? = m.rangeShort()
    return slots.map { s ->
        val title = TITLES.getValue(s.key)
        val base = WidgetView(s.key, title, s.wide)
        when (s.key) {
            "sleep" -> metric("sleep")?.let { m ->
                val h = m.latest ?: 0.0
                base.copy(value = sleepText(h), detail = normal(m))
            } ?: base.copy(empty = noWatch)
            "hrv" -> metric("hrv")?.let { m -> base.copy(value = pyRound(m.latest ?: 0.0).toString(), unit = "ms", detail = normal(m)) }
                ?: base.copy(empty = noWatch)
            "restingHR" -> metric("restingHR")?.let { m -> base.copy(value = pyRound(m.latest ?: 0.0).toString(), unit = "ppm", detail = normal(m)) }
                ?: base.copy(empty = noWatch)
            "steps" -> metric("steps")?.let { m ->
                base.copy(value = integerText(pyRound(m.latest ?: 0.0).toLong()), detail = if (m.label == "Pasos de ayer") null else "último día con datos")
            } ?: base.copy(empty = noWatch)
            "weight" -> (data.measurements.filter { it.kind == "weight" }.maxByOrNull { it.date }?.value ?: metric("weight")?.latest)
                ?.let { base.copy(value = fmt(it, 1).replace('.', ','), unit = "kg") }
                ?: base.copy(empty = "Apunta tu peso")
            "form" -> metric("tsb")?.let { m -> base.copy(value = pyRound(m.latest ?: 0.0).toString(), detail = freshnessText(m.latest ?: 0.0)) }
                ?: base.copy(empty = "Conecta intervals.icu")
            "nextRace" -> nextRace(data, today)?.let { (name, days) ->
                base.copy(value = if (days == 0) "Hoy" else "$days", unit = if (days == 0) "" else if (days == 1) "día" else "días", detail = name)
            } ?: base.copy(empty = "Sin carrera a la vista · Añadir una en Objetivo")
            "badge" -> progress.badges?.next?.firstOrNull()?.let { b -> base.copy(value = b.title, detail = b.progress ?: b.text) }
                ?: base.copy(empty = "Ya las tienes todas")
            "vo2max" -> metric("vo2max")?.let { m -> base.copy(value = pyRound(m.latest ?: 0.0).toString(), detail = normal(m)) }
                ?: base.copy(empty = noWatch)
            "waist" -> data.measurements.filter { it.kind == "waist" }.maxByOrNull { it.date }
                ?.let { base.copy(value = fmt(it.value, 1).replace('.', ','), unit = "cm") } ?: base.copy(empty = "Apunta tu cintura")
            "activity" -> progress.weeklyMinutes.lastOrNull()?.let { p -> base.copy(value = pyRound(p.value).toString(), unit = "min", detail = "de ${progress.weeklyTarget} esta semana") }
                ?: base.copy(empty = noWatch)
            "medals" -> progress.badges?.let { b -> base.copy(value = "Nivel ${b.level}", detail = b.nextLevel) } ?: base
            else -> base  // week: la pinta cada app
        }.let { it.copy(target = widgetTarget(it.key, today, it.value != null || it.key == "week", connect)) }
    }
}

/** La carrera de objetivo o la preparatoria más cercana que aún no ha pasado, y los días que faltan. */
private fun nextRace(data: AppData, today: LocalDate): Pair<String, Int>? {
    val goal = data.goal ?: return null
    val races = listOfNotNull(goal.race?.let { it.name to it.date }) + goal.otherRaces.map { it.name to it.date }
    return races.map { (name, date) -> name to (LocalDate.parse(date).toEpochDays() - today.toEpochDays()).toInt() }
        .filter { it.second >= 0 }.minByOrNull { it.second }
}

/**
 * Los umbrales de la frescura (TSB), en un solo sitio: el widget de Hoy, la fila de Progreso y el glosario dicen lo
 * mismo (crítica de R8 a R7 P4). [Inferencia: los rangos que usa intervals.icu para «fresco» y «óptimo»]
 */
internal fun freshnessText(tsb: Double) = when {
    tsb > 5 -> "fresco"
    tsb < -30 -> "muy cargado"
    tsb < -10 -> "cargado: entrenando fuerte"
    else -> "en equilibrio"
}
