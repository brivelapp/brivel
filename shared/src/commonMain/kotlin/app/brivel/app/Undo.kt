package app.brivel.app

// Deshacer (UX T2; decisión 1 del director del 2026-12-05, R4 P-02 y R3a P6): el texto del aviso de cada acción que se
// puede deshacer, el mismo en las tres plataformas. Cómo se guarda y se deshace: BrivelApp.undoable y BrivelApp.undo.

/** Lo que dice el aviso tras tocar «Deshacer». */
const val UNDONE_TEXT = "Deshecho"

/** «Fuerza», «Carrera»: el nombre del deporte en la tarjeta. */
internal fun sportName(sport: String): String = SPORT_LABEL[sport] ?: "Sesión"

// Para decir adónde pasa una sesión en una frase: «La fuerza pasa al miércoles» (R3a P6)
private val SESSION_IN_TEXT = mapOf("strength" to "la fuerza", "running" to "la carrera", "cycling" to "la bici",
    "swimming_pool" to "la natación", "walking" to "la caminata")

private fun sessionInText(sport: String) = SESSION_IN_TEXT[sport] ?: "la sesión de ${sportName(sport).lowercase()}"

/** «miércoles», para «al miércoles». */
internal fun weekdayInText(date: String): String = WEEKDAY_LABEL.getValue(Planner.weekdayOf(kotlinx.datetime.LocalDate.parse(date))).lowercase()

/** «Fuerza: movida al sábado», o «Fuerza: devuelta a su día» si vuelve al día del plan. */
internal fun moveText(sport: String, to: String, back: Boolean): String =
    "${sportName(sport)}: " + if (back) "devuelta a su día" else "movida al ${weekdayInText(to)}"

/** «Carrera: intercambiada con la del sábado»: la otra sesión de ese deporte pasa al día de esta (R3a P4). */
internal fun swapText(sport: String, to: String): String = "${sportName(sport)}: intercambiada con la del ${weekdayInText(to)}"

/**
 * Lo que pasa al cambiar un día (R3a P6): «Hoy no entrenas. La fuerza pasa al miércoles» al quitarlo, o «Hoy entrenas:
 * Rodaje suave» al ponerlo. Compara la semana antes y después del cambio: cada sesión que había ese día va al primer día
 * de después que gana una de su deporte; si ninguno la gana, no cabe en lo que queda de semana.
 */
internal fun dayChangeText(date: String, minutes: Int, today: String, before: WeekView, after: WeekView): String =
    dayChangeLines(date, minutes, today, before, after).joinToString(". ")

/** Lo mismo, frase a frase: la primera dice el día y las demás, adónde va cada sesión (también para la tarjeta de Hoy). */
internal fun dayChangeLines(date: String, minutes: Int, today: String, before: WeekView, after: WeekView): List<String> {
    val day = if (date == today) "Hoy" else "El ${weekdayInText(date)}"
    if (minutes > 0) return listOf(after.days.first { it.date == date }.items.firstOrNull()?.let { "$day entrenas: ${it.title}" } ?: "$day entrenas")
    fun count(week: WeekView, date: String, sport: String) = week.days.first { it.date == date }.items.count { it.sport == sport }
    val moved = before.days.first { it.date == date }.items.map { item ->
        val to = after.days.firstOrNull { it.date > date && count(after, it.date, item.sport) > count(before, it.date, item.sport) }
        sessionInText(item.sport).replaceFirstChar { it.uppercase() } +
            if (to != null) " pasa al ${weekdayInText(to.date)}" else " no cabe en lo que queda de semana"
    }
    return listOf("$day no entrenas") + moved
}

/** El aviso de borrar una actividad: todo lo que se lleva con ella (AC-2, decisión D de Gabriel del 2026-12-16). */
internal fun activityDeletedText(onGear: Boolean, medals: Int): String {
    val also = listOfNotNull("se le quitan los kilómetros al material".takeIf { onGear }, "pierdes ${if (medals == 1) "1 medalla" else "$medals medallas"}".takeIf { medals > 0 })
    return "Actividad borrada: ya no cuenta en tu plan ni en Progreso" + (if (also.isEmpty()) "" else ", " + also.joinToString(" y ")) + "."
}
