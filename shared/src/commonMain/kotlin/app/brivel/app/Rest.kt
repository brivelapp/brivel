package app.brivel.app

// El descanso entre series, en el núcleo (UX T4; R4 P-04 base y P-05, crítica de R10a a R4 P-02): las tres plataformas
// lo guardan, lo restauran y lo manejan igual, y «Deshacer» de «Serie hecha» y de «Saltar» devuelve también el descanso.
// Es de este dispositivo, como los widgets: no se sincroniza. Cómo se guarda y se maneja: BrivelApp (startRest, rest…).

import kotlinx.serialization.Serializable

/**
 * El descanso en marcha tras apuntar la serie `set` de `exercise` en la sesión de `date`. `endsAt`: cuándo acaba, en
 * milisegundos desde 1970 (cada plataforma cuenta lo que queda desde ahí, también con la app cerrada o la pestaña
 * oculta); `seconds`: lo que duraba al empezar (el anillo). Sigue guardado al acabar, para decir hace cuánto.
 */
@Serializable
data class RestState(val date: String, val exercise: String, val set: Int, val endsAt: Long, val seconds: Int)

/**
 * Pasado este tiempo desde que acabó, el descanso se olvida: «Descanso terminado hace 25:00» ya no ayuda.
 * shortcut: un tope fijo de 15 min; si alguien descansa más entre series y lo echa en falta, que dependa del ejercicio.
 */
const val REST_KEEP_SECONDS = 15 * 60

/** El aviso cuando acaba el descanso con la sesión a la vista (R4 P-04 B; R9: también en texto, no solo el color). */
const val REST_DONE = "Descanso terminado"

/** El cuerpo del aviso de fin del descanso fuera de la app: qué serie viene, o un empujón si no se sabe (R8 §P10). */
fun restNextText(exercise: String?, set: Int) =
    if (exercise.isNullOrEmpty() || set < 1) "A por la siguiente serie." else "Siguiente: serie $set de $exercise"

/** «Descanso terminado hace 1:40», para quien vuelve a la sesión con el descanso ya pasado (R4 P-04); null pasado el tope. */
fun restOverText(secondsAgo: Int): String? =
    if (secondsAgo !in 0 until REST_KEEP_SECONDS) null else "$REST_DONE hace ${secondsAgo / 60}:${(secondsAgo % 60).toString().padStart(2, '0')}"

/** El aviso de «Serie hecha», que lleva «Deshacer»: «Press de banca: serie 2 apuntada». */
internal fun setDoneText(exercise: String, set: Int) = "$exercise: serie $set apuntada"

internal fun setDeletedText(exercise: String, set: Int) = "$exercise: serie $set borrada"

/** El aviso de «Saltar», que lleva «Deshacer». */
internal const val REST_SKIPPED = "Descanso: saltado"

// El botón que abre la fuerza en Hoy y en el Calendario (R3b C7, con el texto de R8: «Seguir · 1 de 4» no decía de qué)
internal const val STRENGTH_START = "Entrenar ahora"
internal const val STRENGTH_SEE = "Ver las series"
internal fun strengthGoOn(done: Int, sets: Int) = "Seguir · $done de $sets ${if (sets == 1) "serie" else "series"}"
