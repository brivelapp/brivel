package app.brivel.app

// Entrenar ahora o apuntarla después (Nicklas, 2026-12-22: no sabía si la pantalla era para durante el entreno o para
// después; aprobado por Gabriel el 2026-12-30). El tiempo del entreno es de este dispositivo, como el descanso (Rest.kt):
// no se sincroniza. Las acciones, en BrivelApp (beginTraining, pauseTraining, finishTraining, saveStrengthDone).

import kotlinx.serialization.Serializable

/** El entreno de `date` en este dispositivo: `startedAt`, desde cuándo corre (null: en pausa); `elapsed`, lo de antes. */
@Serializable
data class TrainingState(val date: String, val startedAt: Long?, val elapsed: Long = 0) {
    fun minutes(now: Long): Int = ((elapsed + (startedAt?.let { (now - it).coerceAtLeast(0) } ?: 0)) / 60_000).toInt()
}

/** La fuerza de hoy con series apuntadas y sin acabar. */
@Serializable
data class StrengthHalf(val done: Int, val sets: Int) {
    val count: String get() = "$done de $sets ${if (sets == 1) "serie" else "series"}"
    val endText: String get() = "Has hecho $count. Se guardan las que has apuntado."
}

/** Los botones de la fuerza de un día: `open` abre la sesión serie a serie y `after`, la lista para apuntarla ya hecha. */
@Serializable
data class StrengthButtons(val open: String?, val after: String?, val half: StrengthHalf?)

/** Un ejercicio en la lista de «Ya la he hecho»: `sets` series iguales; `reps` son segundos si `timed`. */
@Serializable
data class DoneRow(val exercise: String, val sets: Int, val weightKg: Double?, val reps: Int, val timed: Boolean)

/** «3 × 8 · 60 kg», «3 × 30 s»; sin series, «No lo hice». */
fun doneRowText(r: DoneRow): String =
    if (r.sets == 0) "No lo hice" else "${r.sets} × ${if (r.timed) "${r.reps} s" else r.reps}" + (r.weightKg?.let { " · ${kg(it)}" } ?: "")

/** Lo que propone la lista: el peso de hoy y las repeticiones de la última vez con ese peso; si no, el mínimo del rango. */
internal fun doneRows(exercises: List<StrengthExercise>): List<DoneRow> = exercises.map { e ->
    val last = e.previous.lastOrNull { it.kind == null }
    val weight = e.weightKg ?: last?.weightKg
    DoneRow(e.name, e.sets, weight, last?.reps?.takeIf { last.weightKg == weight } ?: e.repsLow, e.timed)
}

const val STRENGTH_AFTER = "Ya la he hecho"
const val STRENGTH_FINISH = "Darla por terminada"
const val STRENGTH_HALF_TITLE = "Fuerza a medias"
const val STRENGTH_HALF_NOTE = "Si no haces nada, esta noche se cierra sola con lo que apuntaste."
const val STRENGTH_END_TITLE = "¿Terminas aquí?"
const val STRENGTH_END_SAVE = "Terminar y guardar"
const val STRENGTH_END_LATER = "Seguir más tarde"
const val STRENGTH_END_BACK = "Volver al entreno"
const val STRENGTH_AFTER_TITLE = "Apuntar lo que ya hiciste"
const val STRENGTH_AFTER_NOTE = "Pulsa un ejercicio para corregir las series, el peso o las repeticiones."
const val STRENGTH_AFTER_SAVE = "Guardar tal cual"
const val STRENGTH_AFTER_SAVE_EDITED = "Guardar"
internal fun trainingText(minutes: Int) = "Entrenando · $minutes min"
internal fun strengthSavedText(sets: Int) = "Fuerza guardada: $sets ${if (sets == 1) "serie" else "series"}"
