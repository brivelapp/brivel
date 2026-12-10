package app.brivel.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.chartView
import app.brivel.app.EQUIPMENT
import app.brivel.app.ExerciseCard
import app.brivel.app.ExerciseHistory
import app.brivel.app.HISTORY_EMPTY
import app.brivel.app.ZONES
import app.brivel.app.dateLabel
import kotlin.math.roundToInt

// Biblioteca de ejercicios (Library.kt del núcleo), como web/src/Library.tsx

@Composable
private fun ExerciseRow(app: BrivelApp, card: ExerciseCard, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.badge)).clickable(onClick = onClick).padding(vertical = Space.text),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radius.badge)).background(Palette.band), contentAlignment = Alignment.Center) {
            ExerciseFigure(app, card.name, 40.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(card.name, fontWeight = FontWeight.Bold)
            Secondary(detail)
        }
        RowChevron()
    }
}

/**
 * La ficha: patrón, material y claves de técnica. Si ya lo has hecho, tu historial va delante y «Cómo se hace» se pliega
 * (R3b C6); si no, la técnica abierta y, al final, qué saldrá en tu historial. Con `onSwap`, por cuáles se puede cambiar
 * (mismo patrón) y, si ya es un cambio (`original`), volver al del plan.
 */
@Composable
fun ExerciseSheet(app: BrivelApp, name: String, original: String?, dismiss: () -> Unit, onSwap: ((String) -> Unit)?) {
    val card = remember(name) { app.exerciseCard(name) } ?: return dismiss()
    val history = remember(name) { app.exerciseHistory(name).takeIf { onSwap == null } }
    val done = history?.days?.isNotEmpty() == true
    AlertDialog(onDismissRequest = dismiss, containerColor = Palette.surface,
        title = { Text(card.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.row)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radius.inset)).background(Palette.band), contentAlignment = Alignment.Center) {
                        ExerciseFigure(app, card.name, 56.dp)
                    }
                    Secondary(listOf(card.patternLabel, card.equipment.joinToString(", "), if (card.timed) "por tiempo" else "por repeticiones").filter { it.isNotEmpty() }.joinToString(" · "))
                }
                @Composable fun technique() {
                    ExerciseFigureFull(app, card.name)
                    if (card.muscles.isNotEmpty()) Secondary("Zona: ${card.zone} · Músculos: ${card.muscles.joinToString(", ")}")
                    if (card.description.isNotEmpty()) Text(card.description, fontSize = Type.body)
                    card.cues.forEach { Text("• $it", fontSize = Type.body) }
                    Source(card.cueSource)
                }
                if (history != null && done) {
                    ExerciseHistoryRows(history)
                    Fold("Cómo se hace", card.zone.ifEmpty { null }) { technique() }
                } else technique()
                if (history != null && !done) {
                    SectionTitle("Tu historial")
                    Secondary(HISTORY_EMPTY)
                }
                if (onSwap != null) {
                    SectionTitle("Cambiar por")
                    original?.let { o -> TonalButton(onClick = { onSwap(o) }) { Text("Volver a $o") } }
                    app.swapOptions(original ?: name).filter { it.name != name }.forEach { o ->
                        ExerciseRow(app, o, o.equipment.joinToString(", ")) { onSwap(o.name) }
                    }
                    Secondary("El cambio vale desde esta sesión; las anteriores siguen con el que hiciste.")
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cerrar") } })
}

/** Lo que has hecho en ese ejercicio: la gráfica (1RM estimado o mejor serie), tus marcas y los últimos días. */
@Composable
private fun ExerciseHistoryRows(h: ExerciseHistory) {
    @Composable fun Line(title: String, detail: String?, value: String) = Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = Type.body)
            detail?.let { Source(it) }
        }
        Text(value, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold, softWrap = false)
    }
    SectionTitle("Tu historial")
    h.chart?.let { c ->
        Line(c.label, null, oneDecimal(c.latest) + if (c.unit.isNotEmpty()) " ${c.unit}" else "")
        // Con nombre, cifras y fechas: la misma línea era muda y sin ejes (R7 P3 y P4)
        val view = chartView(c, 0)
        Sparkline(c.points, null, null, Palette.ok, view.summary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(view.fromLabel, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
            Text(view.toLabel, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
        }
        Source(c.explanation)
    }
    h.records.forEach { r -> Line(r.title, r.date?.let { dateLabel(it) }, r.value) }
    Secondary("Últimos días")
    h.days.forEach { d ->
        Line(dateLabel(d.date), "${d.sets} series" + if (d.volumeKg > 0) " · ${d.volumeKg.roundToInt()} kg movidos" else "", d.best)
    }
}

/**
 * Elegir ejercicios de la biblioteca, buscando por nombre, en una hoja con la lista perezosa (antes un diálogo que pintaba
 * las 1.310 filas): uno para el entreno libre (`choose`) o varios a la vez para el editor de rutina (`many`, R3b C3), con
 * casillas y, abajo y fijos, «Cancelar» y «Añadir N». `added`: los que ya están, que no se ofrecen otra vez.
 */
@Composable
fun ExercisePicker(app: BrivelApp, dismiss: () -> Unit, added: Set<String> = emptySet(), many: ((List<String>) -> Unit)? = null,
                   choose: (String) -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    var mine by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val found = remember(query, mine) { app.libraryByZone(query, null, null, mine).filter { it.name !in added } }
    Sheet(dismiss, changed = picked.isNotEmpty()) {
        Column(Modifier.padding(horizontal = Space.screenX), verticalArrangement = Arrangement.spacedBy(Space.row)) {
            Text(if (many != null) "Añadir ejercicios" else "Añadir ejercicio", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() })
            OutlinedTextField(query, { query = it }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (app.equipment.isNotEmpty()) Chip(selected = mine, label = { Text("Solo con mi material") }, onClick = { mine = !mine })
            Text("${found.size} ejercicios", color = Palette.muted, fontSize = Type.secondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = Space.screenX)) {
            items(found, key = { it.name }) { c ->
                if (many == null) ExerciseRow(app, c, c.patternLabel) { choose(c.name) }
                else {
                    val on = c.name in picked
                    // Toda la fila es la casilla: TalkBack dice el nombre y «marcado»
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.badge))
                        .toggleable(on, role = Role.Checkbox) { picked = if (on) picked - c.name else picked + c.name }
                        .padding(vertical = Space.text), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                        Checkbox(on, onCheckedChange = null)
                        ExerciseFigure(app, c.name, 36.dp)
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontWeight = FontWeight.Bold)
                            Secondary(c.patternLabel)
                        }
                    }
                }
            }
        }
        // Con letra grande, «Cancelar» se partía («Cance-lar») al lado de «Añadir 2»: entonces, uno encima del otro
        val width = rememberTextWidth()
        val style = LocalTextStyle.current.copy(fontSize = Type.body, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.screenX, vertical = Space.group)) {
            val stacked = maxOf(width("Cancelar", style), width("Añadir 99", style)) + 48.dp > (maxWidth - 10.dp) / 2
            @Composable fun cancel(m: Modifier) = SecondaryButton("Cancelar", m, onClick = dismiss)
            @Composable fun add(m: Modifier) = Button({ many?.invoke(picked) }, m.heightIn(min = 50.dp)
                .semantics { liveRegion = LiveRegionMode.Polite; stateDescription = if (picked.size == 1) "1 marcado" else "${picked.size} marcados" },
                enabled = picked.isNotEmpty()) { Text(if (picked.isEmpty()) "Añadir" else "Añadir ${picked.size}", fontSize = Type.body) }
            if (many == null) cancel(Modifier.fillMaxWidth())
            else if (stacked) Column(verticalArrangement = Arrangement.spacedBy(Space.inCard)) { add(Modifier.fillMaxWidth()); cancel(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Space.inCard)) { cancel(Modifier.weight(1f)); add(Modifier.weight(1f)) }
        }
    }
}

private const val PAGE = 60

private const val MY = 5  // «Tus ejercicios»: los 5 más recientes; los demás, buscando

/** En Entrenar: tus ejercicios, todos los demás con búsqueda y filtros de zona y de material, y el material que tienes. */
@Composable
fun LibraryCard(app: BrivelApp, act: Act) {
    var query by rememberSaveable { mutableStateOf("") }
    var zone by rememberSaveable { mutableStateOf<String?>(null) }
    var equipment by rememberSaveable { mutableStateOf<String?>(null) }
    var mine by rememberSaveable { mutableStateOf(false) }
    var owned by rememberSaveable { mutableStateOf(app.equipment) }
    var limit by rememberSaveable { mutableStateOf(PAGE) }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    Module {
            OutlinedTextField(query, { query = it; limit = PAGE }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                Chip(selected = zone == null, label = { Text("Todas") }, onClick = { zone = null; limit = PAGE })
                ZONES.forEach { z ->
                    Chip(selected = zone == z, label = { Text(z) }, onClick = { zone = if (zone == z) null else z; limit = PAGE })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                if (owned.isNotEmpty()) Chip(selected = mine, label = { Text("Mi material") }, onClick = { mine = !mine; limit = PAGE })
                EQUIPMENT.forEach { t ->
                    Chip(selected = equipment == t, label = { Text(t) }, onClick = { equipment = if (equipment == t) null else t; limit = PAGE })
                }
            }
    }
    // Lo que tienes, arriba: el plan solo te propone variantes que puedas hacer con ello (el peso corporal siempre cuenta)
    Fold("Tu material", owned.joinToString(", ").ifEmpty { "Solo tu peso" }) {
        Module {
            ChipRow {
                EQUIPMENT.filter { it != "peso corporal" }.forEach { t ->
                    Chip(selected = t in owned, label = { Text(t) }, onClick = {
                        app.setEquipment(if (t in owned) owned - t else owned + t)
                        owned = app.equipment
                    })
                }
            }
        }
    }
    // Lo que ya has hecho, a un toque: su ficha abre con tu historial delante (R3b C6)
    val filtered = query.isNotBlank() || zone != null || equipment != null || mine
    val myExercises = if (filtered) emptyList() else app.myExercises().take(MY)
    if (myExercises.isNotEmpty()) {
        Text("Tus ejercicios", fontSize = Type.body, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        myExercises.forEach { m -> RowButton(m.name, "última vez: ${dateLabel(m.last).lowercase()}") { shown = m.name } }
        Text("Todos", fontSize = Type.body, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    }
    val list = remember(query, zone, equipment, mine, owned) { app.libraryByZone(query, zone, equipment, mine) }
    Module {
        Text("${list.size} ejercicios", color = Palette.muted, fontSize = Type.secondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        list.take(limit).forEach { c -> ExerciseRow(app, c, c.patternLabel) { shown = c.name } }
        if (list.size > limit) TonalButton(onClick = { limit += PAGE }) { Text("Ver más") }
    }
    if (list.isEmpty() && query.isNotBlank()) Callout("Ningún ejercicio con «${query.trim()}»",
        "Si lo haces y no está en la biblioteca, créalo: luego lo añades a tus rutinas y entrenos.",
        "Nuevo ejercicio «${query.trim()}»", { creating = true })
    shown?.let { ExerciseSheet(app, it, null, { shown = null }, null) }
    if (creating) NewExercise(app, act, query.trim()) { creating = false }
}
