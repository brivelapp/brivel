package app.brivel.android

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.EVIDENCE_MEANING
import app.brivel.app.PlanItem
import app.brivel.app.Reason
import app.brivel.app.SPORT_LABEL
import app.brivel.app.Tone
import app.brivel.app.WeekDot

/** Tarjeta base: superficie, radio 24 y relleno 18. `accent` la remarca (sesión hecha). */
@Composable
fun Module(modifier: Modifier = Modifier, accent: Color? = null, background: Color = Palette.surface,
           content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (accent != null) Modifier.border(1.5.dp, accent, shape) else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Título de pantalla, con algo a la derecha si hace falta (selector, botón). */
@Composable
fun ScreenTitle(text: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            subtitle?.let { Text(it, color = Palette.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            Text(text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        }
        trailing()
    }
}

@Composable
fun SectionTitle(text: String) = Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold)

@Composable
fun Secondary(text: String, color: Color = Palette.muted) = Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
fun Pill(text: String, color: Color = Palette.chip) {
    Text(text, fontFamily = Mono, fontSize = 12.sp, color = Palette.text,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(color).padding(horizontal = 10.dp, vertical = 4.dp))
}

@DrawableRes
fun sportIcon(sport: String): Int = when (sport) {
    "running" -> R.drawable.ic_sport_running
    "cycling" -> R.drawable.ic_sport_cycling
    "swimming_pool", "swimming_open" -> R.drawable.ic_sport_swimming
    "walking" -> R.drawable.ic_sport_walking
    else -> R.drawable.ic_sport_strength
}

@Composable
fun Glyph(@DrawableRes id: Int, size: Dp = 22.dp, tint: Color = Palette.text, label: String? = null) =
    Icon(painterResource(id), contentDescription = label, tint = tint, modifier = Modifier.size(size))

/** Acción de texto: siempre subrayada, para que no se confunda con una etiqueta. */
@Composable
fun LinkText(text: String, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified) =
    Text(text, color = color, fontSize = fontSize, textDecoration = TextDecoration.Underline)

/** Flecha de una fila que se despliega o, con `open` nulo, chevron de una fila que abre algo. */
@Composable
fun RowChevron(open: Boolean? = null) =
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Palette.muted,
        modifier = Modifier.size(18.dp).rotate(when (open) { null -> 0f; true -> 270f; false -> 90f }))

/** Icono de deporte en su pastilla, como en la cabecera de la sesión. */
@Composable
fun SportBadge(sport: String, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(Palette.chip), contentAlignment = Alignment.Center) {
        Glyph(sportIcon(sport), size * 0.56f, label = SPORT_LABEL[sport])
    }
}

@Composable
fun ZoneChip(zone: String) {
    // Mínimos y no medidas fijas: con la letra grande del sistema, «Z2» no cabía en 24 dp de alto
    Box(Modifier.widthIn(min = 40.dp).heightIn(min = 24.dp).clip(RoundedCornerShape(999.dp)).background(Palette.zones[zone] ?: Palette.chip)
        .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(zone, fontFamily = Mono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = if (zone == "Z6") Color.White else Palette.onZone)  // sobre el rojo de Z6, el oscuro daba 3,1:1
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 50.dp)) { Text(text, fontSize = 15.sp) }

/** `container`: Palette.surface sobre una tarjeta teñida («Tu cuerpo hoy»), donde el gris no se distingue. */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, container: Color = Palette.chip, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Palette.text)) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }

/** Botón secundario con contenido propio: la cápsula gris de iOS, en lugar del botón con borde de Material. */
@Composable
fun TonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier.heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.chip, contentColor = Palette.text), content = content)

/**
 * Opción que se elige, como `Chip` de iOS: cápsula gris; elegida, verde suave con borde verde. Mismos parámetros que
 * `FilterChip` de Material, que llevaba esquinas, borde y una marca distintos de iOS y la web.
 */
@Composable
fun Chip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) =
    Box(modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (selected) Palette.okSoft else Palette.chip)
        .border(1.5.dp, if (selected) Palette.ok else Color.Transparent, CircleShape)
        .selectable(selected, role = Role.Checkbox, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Palette.text,  // texto oscuro también elegida: contraste WCAG (2026-11-19)
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)) { label() }
    }

/**
 * «Tu cuerpo hoy»: el color y el icono dicen bien, con cuidado o descanso; debajo, el porqué y, en [actions], lo que se
 * puede hacer (las tres preguntas, R3a P1). Las acciones de texto, en Palette.text: el verde no llega a 4,5:1 sobre el
 * fondo teñido (R9).
 */
@Composable
fun StateCard(tone: Tone, title: String, detail: List<Reason>, source: String? = null, actions: @Composable ColumnScope.() -> Unit = {}) {
    val (bg, fg, icon) = when (tone) {
        Tone.OK -> Triple(Palette.okSoft, Palette.ok, R.drawable.ic_state_ok)
        Tone.CAUTION -> Triple(Palette.cautionSoft, Palette.caution, R.drawable.ic_state_caution)
        Tone.REST -> Triple(Palette.chip, Palette.muted, R.drawable.ic_state_rest)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (detail.isEmpty()) Alignment.CenterVertically else Alignment.Top) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(fg), contentAlignment = Alignment.Center) {
                Glyph(icon, tint = if (tone == Tone.OK) Palette.onOk else Palette.bg)
            }
            Column(Modifier.weight(1f).padding(top = if (detail.isEmpty()) 0.dp else 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                source?.let { Source(it) }
                detail.forEach { ReasonRow(it, fg) }
            }
        }
        // A todo el ancho de la tarjeta: al lado del icono, el 1 a 5 de las preguntas no cabía en fila y se apilaba
        actions()
    }
}

/**
 * Una tarjeta que invita a algo, con su acción y, si se puede, «Cerrar» (Callout de R6; decisión 7 del director: una sola
 * invitación a conectar por pantalla, que se puede cerrar). La misma pieza servirá para los vacíos de Progreso (R3c P4).
 */
@Composable
fun Callout(title: String, text: String, action: String, onAction: () -> Unit, close: (() -> Unit)? = null) = Module {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Secondary(text)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        SecondaryButton(action, onClick = onAction)
        close?.let { TextButton(onClick = it) { LinkText("Cerrar", color = Palette.muted) } }
    }
}

/** Motivo con su etiqueta de evidencia: se toca para ver qué significa. */
@Composable
fun ReasonRow(reason: Reason, color: Color = Palette.caution) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 3.dp).size(3.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(reason.text, fontSize = 14.sp, lineHeight = 20.sp)
            reason.evidence?.let { tag ->
                Text(tag, fontSize = 11.sp, color = Palette.muted, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(Palette.chip)
                        .clickable { open = !open }.padding(horizontal = 8.dp, vertical = 2.dp))
                if (open) Text("${EVIDENCE_MEANING[tag]} Fuentes en la documentación del motor.", fontSize = 12.sp,
                    color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Una sesión: deporte y duración, nombre llano, cómo saber si vas bien y sus pasos con su zona; el nombre técnico al tocar. */
@Composable
fun SessionCard(item: PlanItem, done: Boolean, actions: @Composable ColumnScope.() -> Unit = {}) {
    var details by rememberSaveable { mutableStateOf(false) }
    Module(accent = if (done) Palette.ok else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SportBadge(item.sport)
            Spacer(Modifier.width(10.dp))
            Text(if (item.chosen) "${SPORT_LABEL[item.sport]} · elegida por ti" else SPORT_LABEL[item.sport] ?: "",
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.muted, modifier = Modifier.weight(1f))
            if (done) {
                Glyph(R.drawable.ic_check, 18.dp, Palette.ok)
                Spacer(Modifier.width(4.dp))
                Text("Hecha", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.ok)
                Spacer(Modifier.width(10.dp))
            }
            Text("${item.doneMin ?: item.durationMin}", fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(" min", fontFamily = Mono, fontSize = 13.sp, color = Palette.muted)
        }
        Text(item.title, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold)
        // La cifra manda (2026-11-18): ritmo, vatios o pulso en grande; sin datos aún, cómo saber si vas bien
        val target = item.target
        val actual = item.doneDetail
        if (actual != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
            // Hecha con una actividad: sus datos mandan; lo planificado queda debajo, en pequeño
            Text(actual, fontFamily = Mono, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Secondary("Planificado: ${item.durationMin} min" + (target?.let { " a $it" } ?: ""))
        } else if (target != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(target, fontFamily = Mono, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            item.targetNote?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        } else Secondary(item.hint)
        if (item.steps.isNotEmpty()) {
            // Con letra muy grande, la zona y la duración arriba y el nombre debajo, a lo ancho: entre las dos,
            // «Calentamiento» se partía a media palabra
            val big = LocalDensity.current.fontScale >= 1.5f
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in item.steps) {
                    val reps = if (s.reps > 1) "${s.reps}×" else ""
                    val length = @Composable { Text("$reps${s.meters?.let { "$it m" } ?: minutesText(s.minutes)}", fontFamily = Mono, fontSize = 14.sp, color = Palette.muted) }
                    val name = @Composable { modifier: Modifier ->
                        Column(modifier) {
                            Text(s.name.replaceFirstChar { it.uppercase() }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            s.target?.let { Text(it, fontFamily = Mono, fontSize = 12.sp, color = Palette.muted) }
                            if (item.testKind != null) s.detail?.let { Secondary(it) }  // en un test, cómo se hace cada tramo
                        }
                    }
                    if (big) Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ZoneChip(s.intensityZone)
                            length()
                        }
                        name(Modifier)
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZoneChip(s.intensityZone)
                        name(Modifier.weight(1f))
                        length()
                    }
                }
            }
        }
        if (item.exercises.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.exercises.forEach { Text(it, fontSize = 15.sp) }
            }
        }
        actions()
        TextButton(onClick = { details = !details }) { LinkText(if (details) "Menos detalles" else "Más detalles", fontSize = 13.sp) }
        if (details) {
            Secondary("Nombre técnico: ${item.technicalName}")
            item.notes?.let { Secondary(it) }
            if (item.steps.any { it.detail != null }) item.steps.mapNotNull { s -> s.detail?.let { "${s.name}: $it" } }.forEach { Secondary(it) }
        }
    }
}

/** La semana en círculos: relleno si entrenaste, anillo de color hoy. */
@Composable
fun WeekDots(days: List<WeekDot>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        days.forEach { d ->
            val state = when { d.done -> "hecho"; d.planned -> "planificado"; else -> "libre" }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { contentDescription = "${d.letter}: $state" }) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(if (d.done) Palette.ok else Color.Transparent)
                    .border(2.dp, if (d.isToday) Palette.ok else Palette.chip, CircleShape), contentAlignment = Alignment.Center) {
                    if (d.planned && !d.done) Box(Modifier.size(6.dp).clip(CircleShape).background(Palette.muted))
                }
                Text(d.letter, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Palette.muted)
            }
        }
    }
}

/** Un valor frente a tu rango normal: banda verde = tu rango, marca = el valor (ámbar si se sale hacia el lado malo). */
@Composable
fun RangeBar(value: Double, low: Double, high: Double, domainMin: Double, domainMax: Double, good: Boolean) {
    val span = (domainMax - domainMin).takeIf { it > 0 } ?: 1.0
    fun f(v: Double) = ((v - domainMin) / span).coerceIn(0.0, 1.0).toFloat()
    val mark = if (good) Palette.ok else Palette.caution
    BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(Palette.chip))
        Box(Modifier.offset(x = maxWidth * f(low)).width(maxWidth * (f(high) - f(low))).height(8.dp)
            .clip(RoundedCornerShape(99.dp)).background(Palette.band))
        Box(Modifier.offset(x = maxWidth * f(value) - 2.dp).size(4.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(mark))
    }
}

/** Barra de progreso fina hacia un objetivo (minutos OMS, días de fuerza). */
@Composable
fun ProgressLine(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)).background(Palette.chip)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(99.dp)).background(Palette.ok))
    }
}

fun minutesText(m: Double): String = when {
    m < 1 -> "${(m * 60).toInt()}″"
    m % 1.0 == 0.0 -> "${m.toInt()}′"
    else -> "${m.toInt()}′${((m % 1) * 60).toInt().toString().padStart(2, '0')}″"
}

/**
 * Ancho de un texto en una línea con la letra que tenga puesta la persona. Los sp crecen con el tamaño de letra del
 * sistema y las cajas en dp no: con esto se decide si algo cabe en fila o pasa a otra línea.
 */
@Composable
fun rememberTextWidth(): (String, TextStyle) -> Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return { text, style -> with(density) { measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp() } }
}

/** El título pequeño de un grupo (Ajustes, la bienvenida): en mayúsculas y gris. */
@Composable
fun GroupTitle(title: String) = Text(title.uppercase(), color = Palette.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
    letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))

/** Un título con su dato a la derecha; si con letra grande no caben juntos, el dato baja a la línea siguiente. */
@Composable
fun TitleRow(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) { content() }

@Composable
fun ChipRow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** De dónde sale un dato («Garmin Forerunner 965»): las normas de marca de Garmin lo piden bajo el título, siempre a la vista. */
@Composable
fun Source(text: String) = Text(text, fontSize = 12.sp, color = Palette.muted)

/**
 * Una parte en una línea, como «La más cerca» de Progreso: al tocarla se abre debajo (Progreso y Entrenar). Con
 * [startOpen] se llega a ella desde otra pantalla (un widget de Hoy, R3a P2): se abre y se desplaza a la vista.
 */
@Composable
fun Fold(title: String, line: String?, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(startOpen) { if (startOpen) { open = true; view.bringIntoView() } }
    Module(Modifier.bringIntoViewRequester(view).clickable { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                line?.let { Secondary(it) }
            }
            RowChevron(open)
        }
    }
    if (open) content()
}

/** Un borrador @Serializable (rutina, sesión, carrera…) en el estado que sobrevive a girar y a que el sistema cierre la app. */
inline fun <reified T> jsonSaver(): Saver<T, String> =
    Saver(save = { Json.encodeToString(serializer<T>(), it) }, restore = { Json.decodeFromString(serializer<T>(), it) })

/**
 * La hoja de abajo de Brivel. Con un formulario a medias ([changed]), deslizar, tocar fuera o el atrás no la cierran sin
 * preguntar «¿Descartar los cambios?» (UX-R10a-005, R4 P-10). Sus botones (Guardar, Cancelar) cierran con [close] sin
 * preguntar. [full]: se abre entera, sin el paso a media altura.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(close: () -> Unit, changed: Boolean = false, full: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val dirty by rememberUpdatedState(changed)
    // remember: una lambda nueva en cada pintado volvería a crear el estado de la hoja
    val confirm = remember { { value: SheetValue -> (value != SheetValue.Hidden || !dirty).also { if (!it) asking = true } } }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = full, confirmValueChange = confirm)
    val scope = rememberCoroutineScope()
    // El atrás puede cerrarla sin pasar por confirmValueChange: también se pregunta aquí, y «Seguir editando» la vuelve a abrir
    ModalBottomSheet(onDismissRequest = { if (dirty) asking = true else close() }, sheetState = state,
        containerColor = Palette.surface, content = content)
    if (asking) AlertDialog(onDismissRequest = { asking = false }, containerColor = Palette.surface,
        title = { Text("¿Descartar los cambios?") },
        confirmButton = { TextButton(onClick = { asking = false; close() }) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = { asking = false; scope.launch { state.show() } }) { Text("Seguir editando") } })
}
