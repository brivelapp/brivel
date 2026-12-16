package app.brivel.android

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.NO_ROUTINE_ACTION
import app.brivel.app.TODAY_STRENGTH_START

/** Entrenar (docs/VISION.md §5), como web/src/Train.tsx: empezar un entreno sin plan, tus rutinas y la biblioteca. */
@Composable
fun TrainTab(app: BrivelApp, version: Int, act: Act, nav: Nav) {
    val workout = remember(version) { app.workoutToday }
    val action = remember(version) { app.trainStrengthAction }
    val note = remember(version) { app.noRoutineNote }
    val routines = remember(version) { app.routines }
    val sessions = remember(version) { app.ownSessions.size }
    val activities = remember(version) { app.activities().size }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val page = nav.shownPage(Tab.ENTRENAR)  // cada parte, su pantalla (2026-11-23); la ruta vive en Root (Nav.kt)
    fun go(page: String) = nav.open(Tab.ENTRENAR, page)
    val keep = rememberSaveableStateHolder()  // la raíz sigue igual al volver de una subpantalla (UX-R10a-002)
    fun start(routineId: String?) = act.run { act.openStrength(app.startWorkout(routineId).date) }
    fun count(n: Int, one: String, many: String) = when (n) { 0 -> "Ninguna todavía"; 1 -> "1 $one"; else -> "$n $many" }
    when (page) {
        "record" -> return SubScreen("Grabar con GPS", nav::back) { RecordCard(app, act, version) }
        "sessions" -> return SubScreen("Sesiones", nav::back) { SessionsCard(app, act, version) }
        "routines" -> return SubScreen("Rutinas de fuerza", nav::back) {
            if (workout == null) routines.forEach { r ->
                TonalButton(onClick = { start(r.id) }, modifier = Modifier.fillMaxWidth()) { Text("Empezar «${r.name}» hoy") }
            }
            RoutinesCard(app, act, version)
        }
        "activities" -> return SubScreen("Actividades", nav::back) { ActivitiesCard(app, act, version) }
        "library" -> return SubScreen("Biblioteca de ejercicios", nav::back) { LibraryCard(app, act) }
    }
    keep.SaveableStateProvider("root") { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY),
        verticalArrangement = Arrangement.spacedBy(Space.cards)) {
        ScreenTitle("Entrenar", subtitle = "Por tu cuenta")
        // Por secciones (2026-11-23): arriba, las dos píldoras de lo que se hace ya; debajo, lo tuyo plegado en una línea
        ChipRow {
            PrimaryButton(action) { act.run { act.openStrength(app.openTrainStrength()) } }
            SecondaryButton("Grabar con GPS") { go("record") }
        }
        // Los días con fuerza del plan o de una rutina, la píldora abre esa; sin rutina, debajo (R3b C1, decisión 3)
        if (action == TODAY_STRENGTH_START || note != null) Column {
            if (action == TODAY_STRENGTH_START) TextButton(onClick = { start(null) }, contentPadding = PaddingValues(0.dp)) { LinkText(NO_ROUTINE_ACTION) }
            note?.let { Secondary(it) }
        }
        if (workout != null) Module {
            Text("Hoy: ${workout.name}", fontWeight = FontWeight.Bold)
            Secondary(if (workout.exercises.size == 1) "1 ejercicio" else "${workout.exercises.size} ejercicios")
            TextButton(onClick = { confirmDiscard = true }) { LinkText("Descartar el entreno") }
        }
        GroupTitle("Lo tuyo")
        RowButton("Grabar con GPS", "Carrera, bici o caminata, desde el móvil") { go("record") }
        RowButton("Sesiones", count(sessions, "sesión", "sesiones") + " · carrera, bici, natación") { go("sessions") }
        RowButton("Rutinas de fuerza", count(routines.size, "rutina", "rutinas") + " · sustituyen a la del plan") { go("routines") }
        RowButton("Actividades", count(activities, "actividad", "actividades") + " · subir FIT, GPX o TCX") { go("activities") }
        GroupTitle("Consultar")
        RowButton("Biblioteca de ejercicios", "Busca por zona del cuerpo o material") { go("library") }
        Spacer(Modifier.height(24.dp))
    } }
    if (confirmDiscard) DiscardWorkoutDialog({ confirmDiscard = false }) {
        confirmDiscard = false
        act.run("Entreno descartado: hoy vuelve a tu plan") { app.discardWorkout() }
    }
}

/** Descartar borra también las series apuntadas hoy en ese entreno: se pregunta antes. */
@Composable
fun DiscardWorkoutDialog(dismiss: () -> Unit, confirm: () -> Unit) =
    AlertDialog(onDismissRequest = dismiss, containerColor = Palette.surface,
        title = { Text("¿Descartar el entreno de hoy?") },
        text = { Text("Se borran también las series que has apuntado en él.") },
        confirmButton = { TextButton(onClick = confirm) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } })
