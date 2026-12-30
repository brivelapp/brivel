package app.brivel.app

// La semana del día elegido, debajo del mes (Calendario, opción C; Gabriel, 2026-12-30): el mes y la semana a la vez, con
// «Mover» a la vista en cada sesión que se puede mover. Los textos salen de aquí para las tres plataformas.

import app.brivel.engine.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.serialization.Serializable

/** Una sesión de esa semana, planificada o hecha. `slot`: la del plan, para moverla; null si se hizo fuera del plan. */
@Serializable
data class WeekSession(val title: String, val sport: String, val detail: String, val done: Boolean, val slot: String?, val movable: Boolean)

/** Un día: «Lun 16» y sus sesiones; sin ninguna, «Descanso» (o nada, si ese día aún no había plan). */
@Serializable
data class WeekDayRow(val date: String, val label: String, val spoken: String, val isToday: Boolean, val sessions: List<WeekSession>, val empty: String)

/** «Semana del 16 al 22» con lo hecho frente a lo que toca, y sus siete días. */
@Serializable
data class CalendarWeek(val title: String, val totals: String, val days: List<WeekDayRow>)

private val SHORT_DAY = mapOf("MON" to "Lun", "TUE" to "Mar", "WED" to "Mié", "THU" to "Jue", "FRI" to "Vie", "SAT" to "Sáb", "SUN" to "Dom")

fun buildCalendarWeek(data: AppData, today: LocalDate, date: LocalDate, planner: Planner = Planner(data, today)): CalendarWeek {
    val monday = mondayOf(date)
    val sunday = monday.plusDays(6)
    val week = planner.week(monday)
    val device = data.deviceData(today)
    val since = data.goal?.since ?: ""
    fun month(d: LocalDate) = MONTH_LABEL[d.month.number - 1]
    val from = if (monday.month == sunday.month) "${monday.day}" else "${monday.day} de ${month(monday)}"
    val to = if (monday.month == sunday.month) "${sunday.day}" else "${sunday.day} de ${month(sunday)}"
    val planned = cardioMinutes(week.days, onlyDone = false)
    val totals = listOfNotNull(
        "Cardio ${cardioMinutes(week.days, onlyDone = true)} de ${unitText("$planned", "min")}".takeIf { planned > 0 },
        "Fuerza ${week.days.count { "strength" in it.doneSports }} de ${unitText("${week.strengthDays}", if (week.strengthDays == 1) "día" else "días")}".takeIf { week.strengthDays > 0 },
    ).joinToString(" · ")
    return CalendarWeek(if (today in monday..sunday) "Esta semana, del $from al $to" else "Semana del $from al $to", totals, week.days.map { d ->
        val day = LocalDate.parse(d.date)
        val sessions = (if (d.date < since) emptyList() else d.items).map { i ->
            val done = i.slot in d.doneSports || i.sport in d.doneSports
            WeekSession(i.title, i.sport, unitText("${i.doneMin ?: i.durationMin}", "min"), done, i.slot, movable = !done && !d.isPast && data.hasPlanOn(d.date))
        } + doneActivities(device, d, data.hasPlanOn(d.date)).filter { it.outside }.map { a ->
            WeekSession(a.title, a.sport, unitText("${a.minutes}", "min"), done = true, slot = null, movable = false)
        }
        WeekDayRow(d.date, "${SHORT_DAY.getValue(d.weekday)} ${day.day}", dateLabel(d.date), d.isToday, sessions, if (data.hasPlanOn(d.date)) "Descanso" else "—")
    })
}
