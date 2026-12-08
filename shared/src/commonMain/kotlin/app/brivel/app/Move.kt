package app.brivel.app

// La hoja «Mover» (R3a P4; decisión 10 del director del 2026-12-05: mover, en una hoja), la misma en las tres
// plataformas: todos los días que quedan de la semana, también los ocupados por otra sesión del mismo hueco (se
// intercambian, como en Runna) y, en gris y con su motivo, lo que no se puede elegir (UX-R01-008, UX-R03A-001).

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Un día de la hoja: «Sábado 21», lo que pasaría («Rodaje con cambios: pasa al jueves») y su acción; null: no se elige. */
@Serializable
data class MoveDay(val date: String, val day: String, val note: String, val action: String?)

/** La hoja entera: «Mover «Rodaje suave»», qué cambia y los días. */
@Serializable
data class MoveSheet(val title: String, val text: String, val days: List<MoveDay>)

const val MOVE_HERE = "Mover aquí"
const val MOVE_SWAP = "Intercambiar"

private fun dayLabel(date: String) = LocalDate.parse(date).let { "${WEEKDAY_LABEL.getValue(Planner.weekdayOf(it))} ${it.day}" }

/**
 * `week`: los días de la semana de `date`; `today`: desde cuándo se puede elegir. Un día pasado no ofrece nada. Solo se
 * mueve dentro de la semana: el motor calcula la siguiente con lo que se haga en esta (Planner.moveSessions).
 */
internal fun buildMoveSheet(item: PlanItem, week: List<DayView>, date: String, today: LocalDate): MoveSheet {
    val origin = item.movedFrom ?: date
    val open = date >= today.toString()
    val here = dayLabel(date).replaceFirstChar { it.lowercase() }
    val days = week.filter { it.date != date && it.date >= today.toString() }.map { d ->
        val other = d.items.firstOrNull { it.slot == item.slot }
        val done = other != null && (other.slot in d.doneSports || other.sport in d.doneSports)
        val (note, action) = when {
            done -> "${other!!.title}: ya hecha" to null
            other != null -> "${other.title}: pasa al $here" to MOVE_SWAP
            d.date == origin -> "Su día en el plan" to MOVE_HERE
            d.items.isEmpty() -> "Libre" to MOVE_HERE
            else -> "Con ${d.items.joinToString(" y ") { it.title.lowercase() }}" to MOVE_HERE
        }
        MoveDay(d.date, dayLabel(d.date), note, action.takeIf { open })
    }
    val next = mondayOf(LocalDate.parse(week.first().date)).plusDays(7).toString()
    val later = MoveDay(next, "${dayLabel(next)} y después", "Solo dentro de esta semana: el plan de la siguiente se calcula con lo que hagas", null)
    return MoveSheet("Mover «${item.title}»",
        "Del $here a otro día de esta semana. Solo cambia lo que muevas: si intercambias, la otra sesión pasa al $here.", days + later)
}
