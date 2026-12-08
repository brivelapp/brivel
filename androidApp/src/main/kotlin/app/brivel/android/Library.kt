package app.brivel.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.BrivelApp
import app.brivel.app.EQUIPMENT
import app.brivel.app.ExerciseCard
import app.brivel.app.ZONES
import app.brivel.app.dateLabel
import kotlin.math.roundToInt

// Biblioteca de ejercicios (Library.kt del núcleo), como web/src/Library.tsx

@Composable
private fun ExerciseRow(app: BrivelApp, card: ExerciseCard, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Palette.band), contentAlignment = Alignment.Center) {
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
 * La ficha: patrón, material y claves de técnica. Con `onSwap`, también por cuáles se puede cambiar (mismo patrón) y,
 * si ya es un cambio (`original`), volver al del plan.
 */
@Composable
fun ExerciseSheet(app: BrivelApp, name: String, original: String?, dismiss: () -> Unit, onSwap: ((String) -> Unit)?) {
    val card = remember(name) { app.exerciseCard(name) } ?: return dismiss()
    AlertDialog(onDismissRequest = dismiss, containerColor = Palette.surface,
        title = { Text(card.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Palette.band), contentAlignment = Alignment.Center) {
                        ExerciseFigure(app, card.name, 56.dp)
                    }
                    Secondary(listOf(card.patternLabel, card.equipment.joinToString(", "), if (card.timed) "por tiempo" else "por repeticiones").filter { it.isNotEmpty() }.joinToString(" · "))
                }
                ExerciseFigureFull(app, card.name)
                if (card.muscles.isNotEmpty()) Secondary("Zona: ${card.zone} · Músculos: ${card.muscles.joinToString(", ")}")
                if (card.description.isNotEmpty()) Text(card.description, fontSize = 15.sp)
                card.cues.forEach { Text("• $it", fontSize = 15.sp) }
                Source(card.cueSource)
                if (onSwap == null) ExerciseHistoryRows(app, name)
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
private fun ExerciseHistoryRows(app: BrivelApp, name: String) {
    val h = remember(name) { app.exerciseHistory(name) }
    if (h.days.isEmpty()) return
    @Composable fun Line(title: String, detail: String?, value: String) = Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            detail?.let { Source(it) }
        }
        Text(value, fontFamily = Mono, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, softWrap = false)
    }
    SectionTitle("Tu historial")
    h.chart?.let { c ->
        Line(c.label, null, oneDecimal(c.latest) + if (c.unit.isNotEmpty()) " ${c.unit}" else "")
        Sparkline(c.points, null, null, Palette.ok)
        Source(c.explanation)
    }
    h.records.forEach { r -> Line(r.title, r.date?.let { dateLabel(it) }, r.value) }
    Secondary("Últimos días")
    h.days.forEach { d ->
        Line(dateLabel(d.date), "${d.sets} series" + if (d.volumeKg > 0) " · ${d.volumeKg.roundToInt()} kg movidos" else "", d.best)
    }
}

private const val PICK = 40

/** Elegir un ejercicio de la biblioteca, buscando por nombre: para añadirlo al entreno libre. */
@Composable
fun ExercisePicker(app: BrivelApp, dismiss: () -> Unit, choose: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var mine by rememberSaveable { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, containerColor = Palette.surface,
        title = { Text("Añadir ejercicio") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (app.equipment.isNotEmpty()) Chip(selected = mine, label = { Text("Solo con mi material") }, onClick = { mine = !mine })
                val found = remember(query, mine) { app.libraryByZone(query, null, null, mine) }
                Secondary("${found.size} ejercicios" + if (found.size > PICK) ": escribe para acotar (se ven $PICK)" else "")
                found.take(PICK).forEach { c -> ExerciseRow(app, c, c.patternLabel) { choose(c.name) } }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cancelar") } })
}

private const val PAGE = 60

/** En Entrenar: todos los ejercicios, con búsqueda y filtros de zona y de material, y el material que tienes. */
@Composable
fun LibraryCard(app: BrivelApp) {
    var query by rememberSaveable { mutableStateOf("") }
    var zone by rememberSaveable { mutableStateOf<String?>(null) }
    var equipment by rememberSaveable { mutableStateOf<String?>(null) }
    var mine by rememberSaveable { mutableStateOf(false) }
    var owned by rememberSaveable { mutableStateOf(app.equipment) }
    var limit by rememberSaveable { mutableStateOf(PAGE) }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    Module {
            OutlinedTextField(query, { query = it; limit = PAGE }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(selected = zone == null, label = { Text("Todas") }, onClick = { zone = null; limit = PAGE })
                ZONES.forEach { z ->
                    Chip(selected = zone == z, label = { Text(z) }, onClick = { zone = if (zone == z) null else z; limit = PAGE })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (owned.isNotEmpty()) Chip(selected = mine, label = { Text("Mi material") }, onClick = { mine = !mine; limit = PAGE })
                EQUIPMENT.forEach { t ->
                    Chip(selected = equipment == t, label = { Text(t) }, onClick = { equipment = if (equipment == t) null else t; limit = PAGE })
                }
            }
            val list = remember(query, zone, equipment, mine, owned) { app.libraryByZone(query, zone, equipment, mine) }
            Secondary("${list.size} ejercicios")
            list.take(limit).forEach { c -> ExerciseRow(app, c, c.patternLabel) { shown = c.name } }
            if (list.size > limit) TonalButton(onClick = { limit += PAGE }) { Text("Ver más") }
    }
    // Lo que tienes: el plan solo te propone variantes que puedas hacer con ello (el peso corporal siempre cuenta)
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
    shown?.let { ExerciseSheet(app, it, null, { shown = null }, null) }
}
