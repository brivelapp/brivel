package app.brivel.android

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.brivel.app.EMPTY_GEAR
import app.brivel.app.FailedAction
import app.brivel.app.userMessage
import app.brivel.app.importedText
import app.brivel.app.importingText
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.brivel.app.BadgeView
import app.brivel.app.BadgesScreen
import app.brivel.app.BrivelApp
import app.brivel.app.IMPORT_TOO_BIG
import app.brivel.app.MAX_IMPORT_BYTES
import app.brivel.app.readActivity
import app.brivel.app.Curve
import app.brivel.app.GEAR_LABEL
import app.brivel.app.GearRow
import app.brivel.app.XY
import app.brivel.app.LapRow
import app.brivel.app.unitText
import app.brivel.app.dateLabel
import app.brivel.app.systemToday

// Actividades propias (importar un archivo FIT, GPX o TCX y ver su detalle), material con sus kilómetros y medallas, como
// web/src/Activities.tsx: lo calcula el núcleo y aquí solo se pinta.

/**
 * Una línea del núcleo (puntos dentro de un cuadrado de lado 1) estirada al tamaño que se le dé. Son tramos: la pausa
 * corta la línea en vez de arrastrar el último valor (R7 P10).
 */
@Composable
internal fun LineChart(lines: List<List<XY>>, label: String, modifier: Modifier, color: Color = Palette.ok) =
    Canvas(modifier.semantics { contentDescription = label }) {
        val path = Path()
        lines.forEach { points ->
            if (points.size < 2) return@forEach
            points.forEachIndexed { i, p ->
                val (x, y) = p.x.toFloat() * size.width to p.y.toFloat() * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

@Composable
private fun TableRow(cells: List<String>, header: Boolean = false, label: String? = null) =
    Row(Modifier.fillMaxWidth().then(label?.let { Modifier.semantics(mergeDescendants = true) { contentDescription = it } } ?: Modifier)) {
    cells.forEach {
        Text(it, Modifier.weight(1f), fontSize = if (header) Type.caption else Type.secondary, color = if (header) Palette.muted else Color.Unspecified,
            fontFamily = if (header) null else Mono)
    }
}

/** El detalle de una actividad propia, en una hoja. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitySheet(app: BrivelApp, act: Act, id: String, close: () -> Unit) {
    val a = remember(id) { app.activity(id) } ?: return close()
    Sheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX).padding(bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.group)) {
            Text(a.title, fontSize = Type.cardTitle, fontWeight = FontWeight.Bold)
            Secondary("${a.dateLabel} · ${a.source}")
            // Dos columnas, pero si con letra grande una cifra o su nombre no cabe entera en media pantalla, una: la unidad no se parte
            val textWidth = rememberTextWidth()
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val value = TextStyle(fontFamily = Mono, fontSize = Num.S, fontWeight = FontWeight.SemiBold)
                val label = TextStyle(fontSize = Type.caption)
                val wide = a.stats.any { maxOf(textWidth(it.value, value), textWidth(it.label, label)) > maxWidth / 2 - Space.group }
                Column(verticalArrangement = Arrangement.spacedBy(Space.group)) {
                    a.stats.chunked(if (wide) 1 else 2).forEach { group ->
                        Row(Modifier.fillMaxWidth()) {
                            group.forEach { s ->
                                Column(Modifier.weight(1f)) {
                                    Text(s.label, fontSize = Type.caption, color = Palette.muted)
                                    Text(s.value, fontFamily = Mono, fontSize = Num.S, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (group.size == 1 && !wide) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            // Orden de la pantalla (decisión C, 2026-12-16): cifras → vueltas → zonas → gráficas → recorrido → mejores marcas → material → borrar
            if (a.laps.isNotEmpty()) {
                SectionTitle("Vueltas")
                a.laps.forEach { l -> LapCard(l, a.sport) }
            }
            if (a.zones.isNotEmpty()) {
                SectionTitle(a.zonesTitle)
                Zones(a.zones, meanings = true)
            }
            a.charts.forEach { c ->
                // Una serie constante se dice entera, sin rango («140 ppm todo el rato»); la que cambia lleva «bajo – alto»
                TitleRow {
                    Text(c.label, Modifier.padding(end = Space.row), fontSize = Type.body)
                    if (c.constant == null && c.low.isNotEmpty()) Text("${c.low} – ${c.high}", fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
                }
                if (c.constant != null) Secondary(c.constant!!) else {
                    LineChart(c.lines, c.summary, Modifier.fillMaxWidth().height(56.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(c.from, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
                        Text(c.to, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
                    }
                }
            }
            if (a.charts.isEmpty()) Secondary(a.note ?: "Las gráficas y el recorrido se quedan en el dispositivo que importó o grabó la actividad; aquí está su resumen.")
            if (a.track.isNotEmpty()) {
                LineChart(listOf(a.track), a.trackSummary.ifBlank { "Recorrido" }, Modifier.fillMaxWidth(0.8f).aspectRatio(1f).align(Alignment.CenterHorizontally))
                Source("El recorrido, sin mapa de fondo. Solo está en este móvil.")
            }
            if (a.bests.isNotEmpty()) {
                SectionTitle(a.bestsTitle)
                a.bests.forEach { b ->
                    TitleRow { Text(b.label, Modifier.padding(end = Space.row), fontSize = Type.body); Text(b.value, fontFamily = Mono, fontSize = Type.body) }
                }
            }
            a.gear?.let { Secondary("Material: $it") }
            PrimaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = close)
            // Sin confirmación: se borra y el aviso, con «Deshacer», dice todo lo que se lleva (decisión D, 2026-12-16)
            if (a.deletable) ActionButton(onClick = { act.run { app.deleteActivity(id) }; close() }) { ActionText("Borrar la actividad") }
        }
    }
}

/** Una vuelta como tarjeta: cada dato en su línea y, si con letra grande no caben el nombre y la cifra, la cifra baja; la unidad no se parte (`unitText`). */
@Composable
private fun LapCard(l: LapRow, sport: String) {
    val rows = listOf("Distancia" to l.distance, (if (sport == "cycling") "Velocidad" else "Ritmo") to l.pace,
        "Pulso" to if (l.hr == "–") l.hr else unitText(l.hr, "ppm"))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.bg).padding(Space.inCard)
        .semantics(mergeDescendants = true) { contentDescription = l.label }, verticalArrangement = Arrangement.spacedBy(Space.tight)) {
        TitleRow { Text("Vuelta ${l.n}", Modifier.padding(end = Space.row), fontSize = Type.body, fontWeight = FontWeight.SemiBold); Text(l.time, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold) }
        rows.forEach { (k, v) -> TitleRow { Text(k, Modifier.padding(end = Space.row), fontSize = Type.caption, color = Palette.muted); Text(v, fontFamily = Mono, fontSize = Type.secondary) } }
    }
}

/** El nombre del archivo elegido, para decir cuál falló («roto.fit: …»); sin él, el final de su dirección. */
private fun fileName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> c.takeIf { it.moveToFirst() }?.getString(0) } ?: uri.lastPathSegment ?: "Archivo"

/**
 * Entrenar: las actividades propias y el botón de importar archivos de actividad (R3b C5). Uno o varios a la vez: con uno
 * se abre la actividad; con varios, la lista y el aviso de cuántas, con un error por archivo.
 */
@Composable
fun ActivitiesCard(app: BrivelApp, act: Act, version: Int) {
    val rows = remember(version) { app.activities() }
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }  // no se guarda: «Importando 2 de 3…» dura lo que la importación
    // Sin filtrar por tipo: el sistema da los .fit como application/octet-stream y filtrarlos los esconde (R12, R10a). Se
    // valida el contenido al importar
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || busy != null) return@rememberLauncherForActivityResult
        act.suspend(null) {
            var id: String? = null
            var ok = 0
            val errors = mutableListOf<String>()
            try {
                uris.forEachIndexed { i, uri ->
                    val progress = importingText(i + 1, uris.size)
                    busy = progress
                    if (uris.size > 1) act.show(progress)  // TalkBack oye por cuál va (R9)
                    try {
                        // Leer y convertir el archivo, fuera del hilo principal; apuntarlo, en él: la caché del núcleo
                        // (BrivelApp.cached) solo admite un hilo, como en iOS. El respiro deja pintar «Importando…» antes (UX-R10a-014).
                        val read = withContext(Dispatchers.IO) {
                            // Antes de abrirlo: un archivo enorme elegido sin querer agotaba la memoria y cerraba la app
                            val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: 0  // no todos lo dicen
                            require(size <= MAX_IMPORT_BYTES) { IMPORT_TOO_BIG }
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalArgumentException("No se ha podido abrir el archivo. Elígelo otra vez o vuelve a descargarlo de tu reloj o app.")
                            readActivity(bytes)
                        }
                        delay(50)
                        id = app.addRead(read)
                        ok++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {  // un archivo que no se lee no para los demás
                        val why = userMessage(e, FailedAction.IMPORT)
                        errors += if (uris.size > 1) "${fileName(context, uri)}: $why" else why
                    }
                }
            } finally {
                busy = null
            }
            if (uris.size == 1) open = id
            act.show((listOfNotNull(importedText(ok).takeIf { ok > 0 }) + errors).joinToString(". "))
        }
    }
    open?.let { ActivitySheet(app, act, it) { open = null } }
    Module {
        // Ocupado y no desactivado: así no pierde el foco, y lo que dice se anuncia (R9)
        TonalButton(onClick = { if (busy == null) picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text(busy ?: "Importar archivos FIT, GPX o TCX")
        }
        if (rows.isEmpty()) Secondary("Aún no tienes ninguna. Cuentan en tu plan y en Progreso como las del reloj.")
        (if (all) rows else rows.take(5)).forEach { r ->
            Row(Modifier.fillMaxWidth().clickable { open = r.id }.padding(vertical = Space.tight), verticalAlignment = Alignment.CenterVertically) {
                SportBadge(r.sport, 32.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                    Text(listOfNotNull(dateLabel(r.date), r.detail).joinToString(" · "), fontSize = Type.caption, color = Palette.muted)
                }
                RowChevron()
            }
        }
        if (!all && rows.size > 5) ActionButton(onClick = { all = true }) { ActionText("Ver las ${rows.size}") }
    }
}

/** Perfil: zapatillas y bicis con sus kilómetros. */
@Composable
fun GearCard(app: BrivelApp, act: Act, version: Int) {
    val screen = remember(version) { app.gear() }
    var editing by rememberSaveable(stateSaver = jsonSaver<GearRow?>()) { mutableStateOf<GearRow?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable(stateSaver = jsonSaver<GearRow?>()) { mutableStateOf<GearRow?>(null) }
    Module {
        PrimaryButton("Añadir zapatillas o bici", Modifier.fillMaxWidth()) { adding = true }
        screen.garminNote?.let { Source(it) }
        screen.rows.forEach { g ->
            Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                        Text(g.label + if (g.retired) " · retirado" else if (g.inUse) " · en uso" else "", fontSize = Type.caption, color = Palette.muted)
                    }
                    Text(g.km, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                }
                Text(g.detail, fontSize = Type.caption, color = Palette.muted)
                g.warning?.let { Secondary(it, Palette.caution) }
                // Pasar una de las últimas actividades a otro material del mismo deporte
                val others = screen.rows.filter { it.id != g.id && it.sport == g.sport }
                if (others.isNotEmpty()) g.uses.forEach { u ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(u.text, Modifier.weight(1f), fontSize = Type.label)
                        others.forEach { o ->
                            ActionButton(onClick = { act.run("Actividad cambiada de material") { app.moveGearUse(u.activity, o.id) } }) {
                                ActionText("A «${o.name}»")
                            }
                        }
                    }
                }
                Row {
                    if (!g.inUse) ActionButton(onClick = { act.run("${g.name} está en uso") { app.useGear(g.id) } }) { ActionText("Poner en uso") }
                    if (!g.retired) ActionButton(onClick = { act.run("${g.name} está retirado: conserva sus kilómetros") { app.retireGear(g.id) } }) { ActionText("Retirar") }
                    ActionButton(onClick = { editing = g }) { ActionText("Cambiar") }
                    ActionButton(onClick = { deleting = g }) { ActionText("Borrar") }
                }
            }
        }
        Secondary(if (screen.rows.isEmpty()) EMPTY_GEAR else "Brivel suma los km de cada actividad al material en uso de ese deporte.")
    }
    if (adding || editing != null) GearEditor(app, act, editing) { adding = false; editing = null }
    deleting?.let { g ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = Palette.surface,
            title = { Text("¿Borrar «${g.name}»?") }, text = { Text("Se borran también sus kilómetros apuntados.") },
            confirmButton = { TextButton(onClick = { deleting = null; act.run("Material borrado") { app.deleteGear(g.id) } }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } })
    }
}

private fun km(text: String): Double? = text.trim().replace(',', '.').let {
    if (it.isEmpty()) null else it.toDoubleOrNull() ?: throw IllegalArgumentException("Escribe los kilómetros con números")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GearEditor(app: BrivelApp, act: Act, old: GearRow?, close: () -> Unit) {
    // Lo de partida, para saber si hay cambios que no se deben perder sin preguntar
    val start = remember { listOf(old?.name ?: "", old?.sport ?: GEAR_LABEL.keys.first(), old?.since ?: systemToday().toString(),
        old?.startKm?.takeIf { it > 0 }?.let { oneDecimal(it) } ?: "", old?.limitKm?.let { oneDecimal(it) } ?: "") }
    var name by rememberSaveable { mutableStateOf(start[0]) }
    var sport by rememberSaveable { mutableStateOf(start[1]) }
    var since by rememberSaveable { mutableStateOf(start[2]) }
    var startKm by rememberSaveable { mutableStateOf(start[3]) }
    var limitKm by rememberSaveable { mutableStateOf(start[4]) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        // El selector trabaja en UTC: la fecha elegida es la de ese instante en UTC; no deja elegir un día futuro
        val state = rememberDatePickerState(
            initialSelectedDateMillis = java.time.LocalDate.parse(since).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            })
        DatePickerDialog(onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = {
                state.selectedDateMillis?.let { since = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString() }
                picking = false
            }) { Text("Aceptar") } },  // control nativo: el selector de fecha de Android
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancelar") } }) { DatePicker(state) }
    }
    fun decimal(t: String) = t.filter { it.isDigit() || it == ',' || it == '.' }
    // En una hoja, como los demás formularios con texto (Routines.kt): con imePadding el teclado no tapa «Guardar»
    Sheet(close, changed = listOf(name, sport, since, startKm, limitKm) != start) {
        Column(Modifier.imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.group)) {
            Text(if (old == null) "Añadir material" else "Cambiar material", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (old == null) ChipRow {
                GEAR_LABEL.forEach { (k, label) -> Chip(selected = sport == k, label = { Text(label) }, onClick = { sport = k }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cuenta las actividades desde el ${dateLabel(since).substringAfter(' ')}", Modifier.weight(1f), fontSize = Type.secondary)
                ActionButton(onClick = { picking = true }) { ActionText("Cambiar") }
            }
            OutlinedTextField(startKm, { startKm = decimal(it) }, label = { Text("Kilómetros que ya llevaba") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(limitKm, { limitKm = decimal(it) }, label = { Text("Avisar al pasar de (km, opcional)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            // El error se enseña dentro de la hoja: un aviso de abajo quedaría tapado por ella
            error?.let { Secondary(it, Palette.caution) }
            PrimaryButton("Guardar", Modifier.fillMaxWidth()) {
                try {
                    app.saveGear(old?.id, name, sport, since, km(startKm) ?: 0.0, km(limitKm))
                    act.run("Material guardado") {}
                    close()
                } catch (e: Exception) { error = e.message }
            }
            SecondaryButton("Cancelar", Modifier.fillMaxWidth(), onClick = close)
        }
    }
}

@Composable
private fun BadgeRow(b: BadgeView) = Row(verticalAlignment = Alignment.Top) {
    val earned = b.earned != null
    Box(Modifier.size(40.dp).clip(CircleShape).then(if (earned) Modifier.background(Palette.ok) else Modifier.border(2.dp, Palette.muted, CircleShape)),
        contentAlignment = Alignment.Center) {
        Text("${b.points}", fontWeight = FontWeight.Bold, color = if (earned) Palette.surface else Palette.muted)
    }
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.tight)) {
        Text(b.title, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
        Text(if (earned) "${b.text} Ganada el ${b.earned}." else b.text, fontSize = Type.caption, color = Palette.muted)
        if (!earned) b.progress?.let {
            ProgressLine(b.fraction.toFloat())
            Text(it, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
        }
    }
}

/** Progreso: nivel, puntos, medallas ganadas y las siguientes más cercanas. */
@Composable
fun BadgesCard(badges: BadgesScreen) {
    val all = badges.earned + badges.next
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    Module {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Palette.ok), contentAlignment = Alignment.Center) {
                Text("${badges.level}", color = Palette.surface, fontSize = Type.headline, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text("Nivel ${badges.level} · ${badges.points} ${if (badges.points == 1) "punto" else "puntos"}", fontSize = Type.headline, fontWeight = FontWeight.Bold)
                badges.nextLevel?.let { Secondary(it) }
            }
        }
        badges.garminNote?.let { Source(it) }
        badges.next.firstOrNull()?.let { SectionTitle("La más cerca"); BadgeRow(it) }
        SectionTitle(if (badges.earned.isEmpty()) "Todas" else "Tienes ${badges.earned.size} de ${all.size}")
        all.chunked(3).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                row.forEach { b ->
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Radius.inset)).background(Palette.bg)
                        .border(2.dp, if (shown == b.id) Palette.ok else Color.Transparent, RoundedCornerShape(Radius.inset))
                        .clickable { shown = if (shown == b.id) null else b.id }.padding(Space.row),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.text)) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(if (b.earned != null) Palette.ok else Color.Transparent)
                            .border(2.dp, if (b.earned != null) Palette.ok else Palette.muted, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${b.points}", fontSize = Type.label, fontWeight = FontWeight.Bold, color = if (b.earned != null) Palette.surface else Palette.muted)
                        }
                        Text(b.title, fontSize = Type.caption, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        all.firstOrNull { it.id == shown }?.let { BadgeRow(it) }
    }
}

/** Progreso: curvas de potencia y de ritmo de las actividades propias, como tabla. */
@Composable
fun Curves(curves: List<Curve>) = curves.forEach { c ->
    Module {
        SectionTitle(c.title)
        Secondary("Tu mejor media en cada duración, con las actividades que has importado o grabado.")
        TableRow(listOf("Duración", "Últimos 90 días", "Tu mejor"), header = true)
        c.rows.forEach { r -> TableRow(listOf(r.duration, r.recent, r.best)) }
        c.note?.let { Secondary(it) }
    }
}
