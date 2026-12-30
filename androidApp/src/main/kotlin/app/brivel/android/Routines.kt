package app.brivel.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.brivel.app.EMPTY_ROUTINES
import app.brivel.app.BrivelApp
import app.brivel.app.CustomExercise
import app.brivel.app.PATTERN_LABEL
import app.brivel.app.Routine
import app.brivel.app.RoutineExercise
import app.brivel.app.WEEKDAY_LABEL

// Rutinas propias (Routines.kt del núcleo), como web/src/Routines.tsx: esos días sustituyen a la fuerza del plan

internal val DAY_LETTERS = listOf("MON" to "L", "TUE" to "M", "WED" to "X", "THU" to "J", "FRI" to "V", "SAT" to "S", "SUN" to "D")

/** El aviso general queda detrás de la hoja: los errores al guardar se enseñan dentro de ella. */
internal inline fun attempt(onError: (String?) -> Unit, block: () -> Unit) =
    try { block() } catch (e: IllegalArgumentException) { onError(e.message) }

internal fun daysText(days: List<String>) =
    if (days.isEmpty()) "sin días: no entra en el plan"
    else DAY_LETTERS.filter { it.first in days }.joinToString(", ") { WEEKDAY_LABEL.getValue(it.first).lowercase() }

@Composable
internal fun NumberField(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) =
    OutlinedTextField(if (value == 0) "" else value.toString(), { t -> onChange(t.filter(Char::isDigit).take(3).toIntOrNull() ?: 0) },
        label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier)

/**
 * El editor de rutina, a pantalla completa sobre Root y sin pestañas (decisión 6 del director; R3b C3 con lo que pidieron
 * las críticas): «Cancelar» y «Guardar» arriba y siempre a la vista; lo escrito se guarda en el núcleo a cada cambio, así
 * que girar o que el sistema cierre la app no lo pierden (Rutinas enseña el borrador); «Cancelar» y el atrás con cambios
 * preguntan antes de descartarlos; «Añadir ejercicios» elige varios a la vez; y los días avisan antes de quitárselos a otra
 * rutina (UX-R03b-006).
 */
@Composable
internal fun RoutineEditor(app: BrivelApp, act: Act, id: String, close: () -> Unit) {
    val loaded = remember { runCatching { app.routineToEdit(id) } }
    // Una rutina que ya no existe (borrada en otro dispositivo): vuelve a Rutinas y el aviso dice por qué
    loaded.exceptionOrNull()?.let { e -> LaunchedEffect(Unit) { act.show(e.message); close() }; return }
    var r by remember { mutableStateOf(loaded.getOrThrow()) }  // no se guarda: el borrador vive en el núcleo (saveRoutineDraft)
    var picking by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }  // «¿Descartar los cambios?»
    val all = remember { app.library("", null, null) }
    val scroll = rememberScrollState()
    val title = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { title.requestFocus() } }  // al abrir, el foco en el título (R9)
    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }  // el error está arriba: a la vista
    fun change(next: Routine) { r = next; app.saveRoutineDraft(next) }
    fun timed(name: String) = all.firstOrNull { it.name == name }?.timed == true
    fun setEx(i: Int, e: RoutineExercise) = change(r.copy(exercises = r.exercises.mapIndexed { j, x -> if (j == i) e else x }))
    fun cancel() { if (app.routineDraftList.any { it.id == r.id }) asking = true else close() }
    BackHandler(onBack = ::cancel)  // el atrás del sistema, igual que «Cancelar»
    Column(Modifier.fillMaxSize().background(Palette.bg).imePadding()) {
        // Fija arriba: no se va al desplazar. Con letra grande, «Guardar» baja a su propia fila
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.row, vertical = Space.row), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            SecondaryButton("Cancelar", Modifier.padding(start = Space.inCard), onClick = ::cancel)
            PrimaryButton("Guardar", Modifier.padding(end = Space.inCard)) {
                attempt({ error = it }) { app.saveRoutine(r); act.run("Rutina guardada") { close() } }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.group)) {
            Text(if (id.isEmpty()) "Nueva rutina" else "Editar rutina", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }.focusRequester(title).focusable())
            error?.let { Text(it, color = Palette.caution, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            OutlinedTextField(r.name, { change(r.copy(name = it)) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SectionTitle("Qué días la haces")
            // De 48 dp: en un móvil de 360 dp no caben los siete en una fila, y van en dos (L M X J / V S D), como en la web
            BoxWithConstraints {
                val rows = if (maxWidth < 48.dp * 7 + 8.dp * 6) DAY_LETTERS.chunked(4) else listOf(DAY_LETTERS)
                Column(verticalArrangement = Arrangement.spacedBy(Space.row)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                            row.forEach { (k, l) ->
                                val on = k in r.days
                                Chip(selected = on, label = { Text(l) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    onClick = { change(r.copy(days = if (on) r.days - k else r.days + k)) })
                            }
                            repeat(rows.first().size - row.size) { Spacer(Modifier.weight(1f)) }  // la última fila, con el mismo ancho
                        }
                    }
                }
            }
            // Qué rutina pierde ese día al guardar; se anuncia al elegirlo (R9)
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                app.routineDayNotes(r).forEach { Secondary(it, Palette.caution) }
            }
            Secondary("Esos días sustituye a la fuerza de tu plan. Un día solo puede tener una rutina.")
            SectionTitle("Ejercicios")
            if (r.exercises.isEmpty()) Secondary("Añade los ejercicios: puedes elegir varios a la vez.")
            r.exercises.forEachIndexed { i, e ->
                Module(background = Palette.surface) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        ActionButton(onClick = { change(r.copy(exercises = r.exercises.filterIndexed { j, _ -> j != i })) },
                            modifier = Modifier.semantics { contentDescription = "Quitar ${e.name}" }) { ActionText("Quitar") }
                    }
                    val unit = if (timed(e.name)) "s" else "reps"
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                        NumberField("Series", e.sets, Modifier.weight(1f)) { setEx(i, e.copy(sets = it)) }
                        NumberField("Desde ($unit)", e.low, Modifier.weight(1f)) { setEx(i, e.copy(low = it)) }
                        NumberField("Hasta ($unit)", e.high, Modifier.weight(1f)) { setEx(i, e.copy(high = it)) }
                    }
                    if (i > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                        Text("En superserie con el anterior", modifier = Modifier.weight(1f))
                        Switch(e.linked, { setEx(i, e.copy(linked = it)) })
                    }
                }
            }
            TonalButton(onClick = { picking = true }) { Text("Añadir ejercicios") }
            SectionTitle("Reserva al acabar cada serie")
            ChipRow {
                for (n in 0..5) {
                    Chip(selected = r.rir == n, label = { Text(if (n == 0) "Hasta no poder más" else "$n") }, onClick = { change(r.copy(rir = n)) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp))
                }
            }
            Secondary("Brivel te propone el peso con lo que apuntes, sin subir nunca más de un 10 % de una vez.")
            if (id.isNotEmpty()) ActionButton(onClick = { confirmDelete = true }) { ActionText("Borrar rutina") }
        }
    }
    if (picking) ExercisePicker(app, { picking = false }, added = r.exercises.map { it.name }.toSet(), many = { names ->
        picking = false
        change(r.copy(exercises = r.exercises + names.map { if (timed(it)) RoutineExercise(it, 3, 20, 40) else RoutineExercise(it, 3, 8, 12) }))
    })
    if (asking) AlertDialog(onDismissRequest = { asking = false }, containerColor = Palette.surface,
        title = { Text("¿Descartar los cambios?") },
        confirmButton = { TextButton(onClick = { asking = false; app.discardRoutineDraft(r.id); close() }) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Seguir editando") } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, containerColor = Palette.surface,
        title = { Text("¿Borrar la rutina «${r.name}»?") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; act.run("Rutina borrada") { app.deleteRoutine(id); close() } }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } })
}

/** Un ejercicio propio; desde la Biblioteca sin resultados, con lo buscado como nombre (R3b C6). */
@Composable
internal fun NewExercise(app: BrivelApp, act: Act, start: String = "", close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    var pattern by rememberSaveable { mutableStateOf(PATTERN_LABEL.keys.first()) }
    var timed by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Sheet(close, changed = name != start || pattern != PATTERN_LABEL.keys.first() || timed) {
        Column(Modifier.imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.group)) {
            Text("Nuevo ejercicio", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SectionTitle("Tipo")
            ChipRow { PATTERN_LABEL.forEach { (k, l) -> Chip(selected = pattern == k, label = { Text(l) }, onClick = { pattern = k }) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                Text("Va por tiempo, no por repeticiones", modifier = Modifier.weight(1f))
                Switch(timed, { timed = it })
            }
            error?.let { Text(it, color = Palette.danger) }
            PrimaryButton("Guardar", Modifier.fillMaxWidth()) {
                attempt({ error = it }) { app.saveCustomExercise(CustomExercise(name, pattern, timed)); act.run("Ejercicio guardado") { close() } }
            }
        }
    }
}

/** En Entrenar: las rutinas propias, sus borradores y el botón para crear otra (el editor se abre encima, en Root). */
@Composable
fun RoutinesCard(app: BrivelApp, act: Act, version: Int) {
    var adding by rememberSaveable { mutableStateOf(false) }
    val drafts = remember(version) { app.routineDraftList }
    val draftNew = drafts.firstOrNull { it.id.isEmpty() }
    @Composable fun row(name: String, detail: String, id: String) =
        Row(Modifier.fillMaxWidth().clickable { act.openRoutine(id) }.padding(vertical = Space.text), verticalAlignment = Alignment.CenterVertically) {
            Text(buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name) }
                withStyle(SpanStyle(color = Palette.muted, fontSize = Type.secondary)) { append(" · $detail") }
            }, Modifier.weight(1f))
            RowChevron()
        }
    Module {
        PrimaryButton("Nueva rutina", Modifier.fillMaxWidth()) { act.openRoutine("") }
        // Lo escrito y sin guardar se ve y se retoma (R2 sobre R3b C3)
        draftNew?.let { row(it.name.trim().ifEmpty { "Rutina nueva" }, "borrador sin guardar", "") }
        if (app.routines.isEmpty() && draftNew == null) Secondary(EMPTY_ROUTINES)
        app.routines.forEach { r ->
            val count = if (r.exercises.size == 1) "1 ejercicio" else "${r.exercises.size} ejercicios"
            row(r.name, "$count · ${daysText(r.days)}" + if (drafts.any { it.id == r.id }) " · cambios sin guardar" else "", r.id)
        }
        SectionTitle("Ejercicios propios")
        if (app.customExercises.isEmpty()) Secondary("Si falta alguno en la biblioteca, créalo aquí.")
        app.customExercises.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.name, modifier = Modifier.weight(1f))
                ActionButton(onClick = { act.run("Ejercicio borrado") { app.deleteCustomExercise(e.name) } }) { ActionText("Borrar") }
            }
        }
        TonalButton(onClick = { adding = true }, Modifier.fillMaxWidth()) { Text("Nuevo ejercicio") }
    }
    if (adding) NewExercise(app, act) { adding = false }
}
