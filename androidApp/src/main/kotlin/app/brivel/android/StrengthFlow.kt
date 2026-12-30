package app.brivel.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.DoneRow
import app.brivel.app.STRENGTH_AFTER_NOTE
import app.brivel.app.STRENGTH_AFTER_SAVE
import app.brivel.app.STRENGTH_AFTER_SAVE_EDITED
import app.brivel.app.STRENGTH_AFTER_TITLE
import app.brivel.app.STRENGTH_END_BACK
import app.brivel.app.STRENGTH_END_LATER
import app.brivel.app.STRENGTH_END_SAVE
import app.brivel.app.STRENGTH_END_TITLE
import app.brivel.app.STRENGTH_FINISH
import app.brivel.app.STRENGTH_HALF_NOTE
import app.brivel.app.STRENGTH_HALF_TITLE
import app.brivel.app.StrengthButtons
import app.brivel.app.doneRowText

// Entrenar ahora o apuntarla después (núcleo: StrengthFlow.kt; aprobado por Gabriel el 2026-12-30), como
// web/src/StrengthFlow.tsx y StrengthFlow.swift.

/**
 * Los botones de la fuerza de un día en su detalle. `next`: a dónde va el foco cuando el pulsado desaparece. `b` llega de
 * fuera: leído aquí dentro, Compose no repintaba al guardar, porque nada de lo que recibe cambia.
 */
@Composable
fun StrengthActions(app: BrivelApp, act: Act, date: String, b: StrengthButtons, next: FocusRequester) {
    b.open?.let { PrimaryButton(it, Modifier.focusRequester(next)) { act.openStrength(date) } }
    if (b.half != null) SecondaryButton(STRENGTH_FINISH) { act.run(next = next) { app.finishTraining(date) } }
    b.after?.let { After(app, act, date, it, primary = b.open == null, next) }
}

/** Lo mismo en la tarjeta de Hoy: un botón por fila y, a medias, cuánto falta. */
@Composable
fun StrengthCard(app: BrivelApp, act: Act, date: String, b: StrengthButtons, next: FocusRequester) {
    b.half?.let { h ->
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(STRENGTH_HALF_TITLE, fontSize = Type.body, fontWeight = FontWeight.Bold)
            Text(h.count, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Palette.chip)) {
            Box(Modifier.fillMaxWidth(h.done.toFloat() / h.sets.coerceAtLeast(1)).height(6.dp).background(Palette.ok))
        }
    }
    b.open?.let { PrimaryButton(if (b.half != null) "Seguir" else it, Modifier.fillMaxWidth()) { act.openStrength(date) } }
    if (b.half != null) {
        SecondaryButton(STRENGTH_FINISH, Modifier.fillMaxWidth()) { act.run(next = next) { app.finishTraining(date) } }
        Secondary(STRENGTH_HALF_NOTE)
    }
    b.after?.let { After(app, act, date, it, primary = b.open == null, next, Modifier.fillMaxWidth()) }
}

/** «Ya la he hecho», con su lista. */
@Composable
private fun After(app: BrivelApp, act: Act, date: String, text: String, primary: Boolean, next: FocusRequester, modifier: Modifier = Modifier) {
    var open by rememberSaveable(date) { mutableStateOf(false) }
    if (primary) PrimaryButton(text, modifier) { open = true } else SecondaryButton(text, modifier) { open = true }
    if (open) DoneSheet(app, date, close = { open = false }) { rows -> open = false; act.run(next = next) { app.saveStrengthDone(date, rows) } }
}

/** «¿Terminas aquí?»: con series por hacer, «Terminar» pregunta qué hacer con lo apuntado. */
@Composable
fun EndSheet(text: String, finish: () -> Unit, later: () -> Unit, back: () -> Unit) = Sheet(back) {
    Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
        verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
        Text(STRENGTH_END_TITLE, fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
        Secondary(text)
        PrimaryButton(STRENGTH_END_SAVE, Modifier.fillMaxWidth(), onClick = finish)
        SecondaryButton(STRENGTH_END_LATER, Modifier.fillMaxWidth(), onClick = later)
        SecondaryButton(STRENGTH_END_BACK, Modifier.fillMaxWidth(), onClick = back)
    }
}

/** Los ejercicios con lo que tocaba, para guardar tal cual o corregir. Sin cronómetro ni descansos. */
@Composable
private fun DoneSheet(app: BrivelApp, date: String, close: () -> Unit, save: (List<DoneRow>) -> Unit) {
    val plan = remember(date) { app.strengthDoneRows(date) }
    var rows by rememberSaveable(date, stateSaver = jsonSaver<List<DoneRow>>()) { mutableStateOf(plan) }
    var open by rememberSaveable(date) { mutableIntStateOf(-1) }
    fun change(i: Int, row: DoneRow) { rows = rows.mapIndexed { n, r -> if (n == i) row else r } }
    Sheet(close, changed = rows != plan) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
            Text(STRENGTH_AFTER_TITLE, fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
            Secondary(STRENGTH_AFTER_NOTE)
            rows.forEachIndexed { i, r ->
                FlowRow(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { open = if (open == i) -1 else i }
                    .semantics(mergeDescendants = true) { stateDescription = if (open == i) "abierto" else "cerrado" }.padding(vertical = Space.inCard),
                    horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(r.exercise, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.text)) {
                        Text(doneRowText(r), fontFamily = Mono, fontSize = Type.secondary, color = Palette.muted)
                        RowChevron(open == i)
                    }
                }
                if (open == i) FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.inCard), verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
                    Number("Series", r.sets.toString()) { change(i, r.copy(sets = (it.toIntOrNull() ?: 0).coerceIn(0, 20))) }
                    Number(if (r.timed) "Segundos" else "Repeticiones", r.reps.takeIf { it > 0 }?.toString() ?: "") { change(i, r.copy(reps = it.toIntOrNull() ?: 0)) }
                    Number("Peso (kg)", r.weightKg?.let { kgField(it) } ?: "", decimal = true) {
                        change(i, r.copy(weightKg = it.replace(',', '.').toDoubleOrNull()?.takeIf { w -> w > 0 }))
                    }
                }
            }
            PrimaryButton(if (rows == plan) STRENGTH_AFTER_SAVE else STRENGTH_AFTER_SAVE_EDITED, Modifier.fillMaxWidth()) { save(rows) }
        }
    }
}

private fun kgField(w: Double) = (if (w % 1.0 == 0.0) "${w.toInt()}" else "$w").replace('.', ',')

/** Un número de la lista. Lo escrito vive aquí: «42,» a medio escribir aún no es un número. */
@Composable
private fun Number(label: String, value: String, decimal: Boolean = false, change: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value) }
    OutlinedTextField(text, { t ->
        text = t.filter { it.isDigit() || decimal && it in ".," }.take(if (decimal) 6 else 3)
        change(text)
    }, Modifier.widthIn(min = 96.dp, max = 140.dp), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number))
}
