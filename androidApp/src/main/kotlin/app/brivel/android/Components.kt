package app.brivel.android

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.BrivelApp
import app.brivel.app.DoneActivity
import app.brivel.app.EVIDENCE_MEANING
import app.brivel.app.PlanItem
import app.brivel.app.Reason
import app.brivel.app.SPORT_LABEL
import app.brivel.app.Tone
import app.brivel.app.WeekDot
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** Tarjeta base: superficie, radio 24 y relleno 18. `accent` la remarca (sesión hecha). */
/** Dentro de una tarjeta que se ha abierto ([Fold]): lo que lleva dentro no pinta otra tarjeta suelta, es la misma. */
val LocalInCard = compositionLocalOf { false }

@Composable
fun Module(modifier: Modifier = Modifier, accent: Color? = null, background: Color = Palette.surface,
           content: @Composable ColumnScope.() -> Unit) {
    if (LocalInCard.current && accent == null) return Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.inCard), content = content)
    val shape = RoundedCornerShape(Radius.card)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (accent != null) Modifier.border(1.5.dp, accent, shape) else Modifier)
            .padding(Space.screenX),
        verticalArrangement = Arrangement.spacedBy(Space.inCard),
        content = content,
    )
}

/**
 * Cabecera de pantalla, «título primero» (R5 §P1): el título de 26 siempre en el mismo sitio (en una caja de 48 dp, como la
 * acción de la derecha y el «volver» de la izquierda) y, debajo, el subtítulo de 14.
 */
@Composable
fun ScreenTitle(text: String, subtitle: String? = null, leading: @Composable RowScope.() -> Unit = {}, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = Space.row)) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.hair)) {
            Box(Modifier.heightIn(min = Target.min), contentAlignment = Alignment.CenterStart) {
                Text(text, fontSize = Type.screenTitle, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
            }
            subtitle?.let { Text(it, color = Palette.muted, fontSize = Type.secondary, fontWeight = FontWeight.Medium) }
        }
        trailing()
    }
}

/** El «volver» de una subpantalla: chevron de 24 dentro de 48 dp. */
@Composable
fun BackButton(label: String, onClick: () -> Unit) =
    IconButton(onClick, Modifier.semantics { contentDescription = label }) { Glyph(R.drawable.ic_chevron_left, 24.dp) }

@Composable
fun SectionTitle(text: String, color: Color = Palette.text) = Text(text, color = color, fontSize = Type.body, fontWeight = FontWeight.Bold)

@Composable
fun Secondary(text: String, color: Color = Palette.muted) = Text(text, color = color, fontSize = Type.secondary, lineHeight = 20.sp)

@Composable
fun Pill(text: String, color: Color = Palette.chip) {
    Text(text, fontFamily = Mono, fontSize = Type.caption, color = Palette.text,
        modifier = Modifier.clip(RoundedCornerShape(Radius.pill)).background(color).padding(horizontal = Space.inCard, vertical = Space.tight))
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

/**
 * La acción menor: una cápsula de 36 dp que se toca en 48. Toda acción parece un botón; el subrayado queda
 * para los enlaces a páginas web (Gabriel, 2026-12-30; regla `accion-subrayada`). [container]: surface sobre una tarjeta teñida.
 */
@Composable
fun ActionButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, container: Color = Palette.chip, content: @Composable RowScope.() -> Unit) =
    Box(modifier.heightIn(min = Target.min).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}, contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) Palette.text else Palette.muted) {
            Row(Modifier.heightIn(min = 36.dp).clip(CircleShape).background(container).padding(horizontal = Space.group, vertical = Space.tight),
                verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }

/** El texto de una [ActionButton]. */
@Composable
fun ActionText(text: String, color: Color = Color.Unspecified) = Text(text, color = color, fontSize = Type.secondary, fontWeight = FontWeight.SemiBold)

/** Un enlace de verdad: abre una página web en el navegador. */
@Composable
fun WebLink(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onClick: () -> Unit) =
    TextButton(onClick, modifier) { Text(text, color = color, textDecoration = TextDecoration.Underline) }  // WebLink

/** Flecha de una fila que se despliega o, con `open` nulo, chevron de una fila que abre algo. */
@Composable
fun RowChevron(open: Boolean? = null) =
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Palette.muted,
        modifier = Modifier.size(18.dp).rotate(when (open) { null -> 0f; true -> 270f; false -> 90f }))

/** Icono de deporte en su pastilla, como en la cabecera de la sesión. */
@Composable
fun SportBadge(sport: String, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(Radius.badge)).background(Palette.chip), contentAlignment = Alignment.Center) {
        Glyph(sportIcon(sport), size * 0.56f, label = SPORT_LABEL[sport])
    }
}

@Composable
fun ZoneChip(zone: String) {
    // Mínimos y no medidas fijas: con la letra grande del sistema, «Z2» no cabía en 24 dp de alto
    Box(Modifier.widthIn(min = 40.dp).heightIn(min = 24.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.zones[zone] ?: Palette.chip)
        .padding(horizontal = Space.text), contentAlignment = Alignment.Center) {
        Text(zone, fontFamily = Mono, fontSize = Type.caption, fontWeight = FontWeight.SemiBold,
            color = if (zone == "Z6") Color.White else Palette.onZone)  // sobre el rojo de Z6, el oscuro daba 3,1:1
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 50.dp), enabled) { Text(text, fontSize = Type.body, textAlign = TextAlign.Center) }

/** `container`: Palette.surface sobre una tarjeta teñida («Tu cuerpo hoy»), donde el gris no se distingue. */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, container: Color = Palette.chip, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Palette.text)) {
        Text(text, fontSize = Type.body, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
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
        .selectable(selected, role = Role.Checkbox, onClick = onClick).padding(horizontal = Space.cards, vertical = Space.row),
        contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Palette.text,  // texto oscuro también elegida: contraste WCAG (2026-11-19)
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = Type.secondary, fontWeight = FontWeight.SemiBold)) { label() }
    }

/**
 * «Tu cuerpo hoy»: el color y el icono dicen bien, con cuidado o descanso; debajo, el porqué y, en [actions], lo que se
 * puede hacer (las tres preguntas, R3a P1). Las acciones de texto, en Palette.text: el verde no llega a 4,5:1 sobre el
 * fondo teñido (R9).
 */
@Composable
fun StateCard(tone: Tone, title: String, detail: List<Reason>, source: String? = null, why: List<Reason> = emptyList(),
    actions: @Composable ColumnScope.() -> Unit = {}) {
    var open by rememberSaveable { mutableStateOf(false) }  // «Por qué»: lo de siempre, a un toque (Gabriel, 2026-12-29)
    val (bg, fg, icon) = when (tone) {
        Tone.OK -> Triple(Palette.okSoft, Palette.ok, R.drawable.ic_state_ok)
        Tone.CAUTION -> Triple(Palette.cautionSoft, Palette.caution, R.drawable.ic_state_caution)
        Tone.REST -> Triple(Palette.chip, Palette.muted, R.drawable.ic_state_rest)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.group)).background(bg).padding(Space.cards),
        verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.group),
            verticalAlignment = if (detail.isEmpty()) Alignment.CenterVertically else Alignment.Top) {
            // El icono, solo cuando algo cambia el día: con el porqué guardado basta una línea
            if (why.isEmpty()) Box(Modifier.size(44.dp).clip(CircleShape).background(fg), contentAlignment = Alignment.Center) {
                Glyph(icon, tint = if (tone == Tone.OK) Palette.onOk else Palette.bg)
            }
            Column(Modifier.weight(1f).padding(top = if (detail.isEmpty()) 0.dp else Space.hair), verticalArrangement = Arrangement.spacedBy(Space.text)) {
                if (why.isEmpty()) Text(title, fontSize = Type.headline, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = Type.headline, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    ActionButton(onClick = { open = !open }, Modifier.semantics { stateDescription = if (open) "abierto" else "cerrado" }, container = Palette.surface) { ActionText(if (open) "Ocultar" else "Por qué") }
                }
                source?.let { Source(it) }
                (if (open) detail + why else detail).forEach { ReasonRow(it, fg) }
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
fun Callout(title: String, text: String, action: String, onAction: () -> Unit, close: (() -> Unit)? = null, closeText: String = "Cerrar") = Module {
    Text(title, fontSize = Type.body, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Secondary(text)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.inCard), verticalArrangement = Arrangement.spacedBy(Space.text),
        itemVerticalAlignment = Alignment.CenterVertically) {
        SecondaryButton(action, onClick = onAction)
        close?.let { SecondaryButton(closeText, onClick = it) }
    }
}

/** Motivo con su etiqueta de evidencia: se toca para ver qué significa. */
@Composable
fun ReasonRow(reason: Reason, color: Color = Palette.caution) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth()) {
        // fuera de la escala: 3 dp bajan la marca a la altura de la primera línea
        Box(Modifier.padding(top = 3.dp).size(3.dp, 16.dp).clip(RoundedCornerShape(Radius.mark)).background(color))  // fuera de la escala
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(reason.text, fontSize = Type.secondary, lineHeight = 20.sp)
            reason.evidence?.let { tag ->
                Text(tag, fontSize = Type.caption, color = Palette.muted, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = Space.tight).clip(RoundedCornerShape(Radius.cell)).background(Palette.chip)
                        .clickable { open = !open }.padding(horizontal = Space.row, vertical = Space.hair))
                if (open) Text("${EVIDENCE_MEANING[tag]} Fuentes en la documentación del motor.", fontSize = Type.caption,
                    color = Palette.muted, modifier = Modifier.padding(top = Space.tight))
            }
        }
    }
}

/** La cabecera de toda tarjeta de sesión: icono, deporte, «Hecha» y minutos. La usan lo planificado y lo hecho fuera del plan. */
@Composable
fun CardHead(sport: String, label: String, done: Boolean, minutes: Int, check: Boolean, title: String? = null) {
    val big = LocalDensity.current.fontScale >= 1.5f
    // En Hoy, el nombre de la sesión en la cabecera, sin repetir antes el deporte: lo dice el icono (Gabriel, 2026-12-29).
    // Con letra muy grande baja a su fila, para que los minutos no lo aplasten
    if (title != null && big) Text(title, fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
    Row(verticalAlignment = Alignment.CenterVertically) {
        SportBadge(sport)
        Spacer(Modifier.width(10.dp))
        if (title != null && !big) Text(title, fontSize = Type.cardTitle, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.weight(1f).semantics { heading() })
        else Text(label, fontSize = Type.label, fontWeight = FontWeight.SemiBold, color = Palette.muted, modifier = Modifier.weight(1f))
        if (done) {
            if (check) {
                Glyph(R.drawable.ic_check, 18.dp, Palette.ok)
                Spacer(Modifier.width(4.dp))
            }
            Text("Hecha", fontSize = Type.label, fontWeight = FontWeight.Bold, color = Palette.ok)
            Spacer(Modifier.width(10.dp))
        }
        Text("$minutes", fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold)
        Text(" min", fontFamily = Mono, fontSize = Type.label, color = Palette.muted)
    }
}

/** Abre el detalle de una actividad hecha, en su hoja: un control de 48 dp con su flecha, el mismo en todas las pantallas. */
@Composable
fun OpenActivity(app: BrivelApp, act: Act, id: String, title: String, label: String = "Ver la actividad") {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    ActionButton(onClick = { open = true }, Modifier.semantics { contentDescription = "Ver la actividad: $title" }) {
        ActionText(label)
        Glyph(R.drawable.ic_chevron_right, 18.dp, tint = Palette.ok)
    }
    if (open) ActivitySheet(app, act, id) { open = false }
}

/**
 * Lo hecho que no cuenta por ninguna sesión del plan, con la misma tarjeta que una sesión planificada y hecha (mismo icono,
 * título, cifras, «Hecha» y subtítulo): como mucho cambia una palabra del subtítulo («Fuera del plan»). `compact`: la de Hoy.
 */
@Composable
fun DoneCard(app: BrivelApp, act: Act, a: DoneActivity, compact: Boolean = false) {
    Module(accent = Palette.ok) {
        CardHead(a.sport, SPORT_LABEL[a.sport] ?: "", true, a.minutes, check = !compact, title = a.title.takeIf { compact })
        Text(a.title, fontSize = Type.cardTitle, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
        val detail = a.detail
        if (compact) Secondary(detail ?: "")
        else if (detail != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.bg)
            .padding(horizontal = Space.screenY, vertical = Space.group)) {
            Text(detail, fontFamily = Mono, fontSize = Type.title, fontWeight = FontWeight.SemiBold)
        }
        a.subtitle?.let { Secondary(it) }
        a.id?.let { OpenActivity(app, act, it, a.title, if (compact) "Detalles" else "Ver la actividad") }
    }
}

/** Una sesión: deporte y duración, nombre llano, cómo saber si vas bien y sus pasos con su zona; el nombre técnico al tocar. */
@Composable
fun SessionCard(app: BrivelApp, act: Act, item: PlanItem, done: Boolean, actions: @Composable ColumnScope.() -> Unit = {}) {
    var details by rememberSaveable { mutableStateOf(false) }
    Module(accent = if (done) Palette.ok else null) {
        CardHead(item.sport, if (item.chosen) "${SPORT_LABEL[item.sport]} · elegida por ti" else SPORT_LABEL[item.sport] ?: "", done,
            item.doneMin ?: item.durationMin, check = true)
        Text(item.title, fontSize = Type.cardTitle, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
        // La cifra manda (2026-11-18): ritmo, vatios o pulso en grande; sin datos aún, cómo saber si vas bien
        val target = item.target
        val actual = item.doneDetail
        if (actual != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.bg)
            .padding(horizontal = Space.screenY, vertical = Space.group)) {
            // Hecha con una actividad: sus datos mandan; lo planificado queda debajo, en pequeño
            Text(actual, fontFamily = Mono, fontSize = Type.title, fontWeight = FontWeight.SemiBold)
            Secondary("Planificado: ${item.durationMin} min" + (target?.let { " a $it" } ?: ""))
        } else if (target != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.bg)
            .padding(horizontal = Space.screenY, vertical = Space.group)) {
            Text(target, fontFamily = Mono, fontSize = Num.L, fontWeight = FontWeight.SemiBold)
            item.targetNote?.let { Text(it, fontSize = Type.body, fontWeight = FontWeight.Bold) }
        } else Secondary(item.hint)
        item.doneNote?.let { Secondary(it) }
        item.doneId?.let { OpenActivity(app, act, it, item.title) }
        if (item.steps.isNotEmpty()) {
            // Con letra muy grande, la zona y la duración arriba y el nombre debajo, a lo ancho: entre las dos,
            // «Calentamiento» se partía a media palabra
            val big = LocalDensity.current.fontScale >= 1.5f
            Column(verticalArrangement = Arrangement.spacedBy(Space.row)) {
                for (s in item.steps) {
                    val length = @Composable { Text(s.lengthText, fontFamily = Mono, fontSize = Type.secondary, color = Palette.muted) }
                    val name = @Composable { modifier: Modifier ->
                        Column(modifier) {
                            Text(s.name.replaceFirstChar { it.uppercase() }, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                            s.target?.let { Text(it, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted) }
                            if (item.testKind != null) s.detail?.let { Secondary(it) }  // en un test, cómo se hace cada tramo
                        }
                    }
                    if (big) Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                            ZoneChip(s.intensityZone)
                            length()
                        }
                        name(Modifier)
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                        ZoneChip(s.intensityZone)
                        name(Modifier.weight(1f))
                        length()
                    }
                }
            }
        }
        if (item.exercises.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                item.exercises.forEach { Text(it, fontSize = Type.body) }
            }
        }
        actions()
        ActionButton(onClick = { details = !details }) { ActionText(if (details) "Menos detalles" else "Más detalles") }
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
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.text),
                modifier = Modifier.semantics { contentDescription = "${d.letter}: $state" }) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(if (d.done) Palette.ok else Color.Transparent)
                    .border(2.dp, if (d.isToday) Palette.ok else Palette.chip, CircleShape), contentAlignment = Alignment.Center) {
                    if (d.planned && !d.done) Box(Modifier.size(6.dp).clip(CircleShape).background(Palette.muted))
                }
                Text(d.letter, fontSize = Type.caption, fontWeight = FontWeight.SemiBold, color = Palette.muted)
            }
        }
    }
}

/** Un valor frente a tu rango: banda verde = tu rango, marca = el valor (ámbar si se sale hacia el lado malo). */
@Composable
fun RangeBar(value: Double, low: Double, high: Double, domainMin: Double, domainMax: Double, good: Boolean) {
    val span = (domainMax - domainMin).takeIf { it > 0 } ?: 1.0
    fun f(v: Double) = ((v - domainMin) / span).coerceIn(0.0, 1.0).toFloat()
    val mark = if (good) Palette.ok else Palette.caution
    BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.chip))
        Box(Modifier.offset(x = maxWidth * f(low)).width(maxWidth * (f(high) - f(low))).height(8.dp)
            .clip(RoundedCornerShape(Radius.pill)).background(Palette.band))
        Box(Modifier.offset(x = maxWidth * f(value) - 2.dp).size(4.dp, 16.dp).clip(RoundedCornerShape(Radius.mark)).background(mark))
    }
}

/** Barra de progreso fina hacia un objetivo (minutos OMS, días de fuerza). */
@Composable
fun ProgressLine(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.chip)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.ok))
    }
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
fun GroupTitle(title: String) = Text(title.uppercase(), color = Palette.muted, fontSize = Type.caption, fontWeight = FontWeight.Bold,
    letterSpacing = 0.6.sp, modifier = Modifier.padding(start = Space.tight, top = Space.tight))

/** Un título con su dato a la derecha; si con letra grande no caben juntos, el dato baja a la línea siguiente. */
@Composable
fun TitleRow(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) { content() }

@Composable
fun ChipRow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.row), verticalArrangement = Arrangement.spacedBy(Space.row)) { content() }

/** Un texto con su interruptor: se pulsa toda la fila, y TalkBack lee los dos juntos (suelto decía «interruptor», sin de qué). */
@Composable
fun SwitchRow(checked: Boolean, change: (Boolean) -> Unit, text: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = Target.min).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
        Box(Modifier.weight(1f)) { text() }
        Switch(checked, onCheckedChange = null)
    }

/** El selector de fecha de Android. Las fechas, AAAA-MM-DD; [allowed] dice cuáles se pueden elegir. Trabaja en UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPicker(day: String?, allowed: (String) -> Boolean, close: () -> Unit, pick: (String) -> Unit) {
    fun text(utc: Long) = java.time.Instant.ofEpochMilli(utc).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = day?.let { java.time.LocalDate.parse(it).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() },
        selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = allowed(text(utcTimeMillis)) })
    DatePickerDialog(onDismissRequest = close,
        confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { pick(text(it)) }; close() }) { Text("Aceptar") } },  // control nativo: el selector de fecha de Android
        dismissButton = { TextButton(onClick = close) { Text("Cancelar") } }) { DatePicker(state) }
}

/** El nombre de un control, encima, como en los formularios de la web y de iOS. */
@Composable
fun FieldLabel(text: String) = Text(text, color = Palette.muted, fontSize = Type.label, fontWeight = FontWeight.SemiBold)

/** Dos píldoras a medias, como en iOS y la web; en una pantalla estrecha o con letra grande, cada una en su línea. */
@Composable
fun ButtonPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) = BoxWithConstraints {
    if (maxWidth / LocalDensity.current.fontScale < 300.dp) Column(verticalArrangement = Arrangement.spacedBy(Space.row)) {
        first(Modifier.fillMaxWidth()); second(Modifier.fillMaxWidth())
    } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
        first(Modifier.weight(1f).fillMaxHeight()); second(Modifier.weight(1f).fillMaxHeight())
    }
}

/** De dónde sale un dato («Garmin Forerunner 965»): las normas de marca de Garmin lo piden bajo el título, siempre a la vista. */
@Composable
fun Source(text: String) = Text(text, fontSize = Type.caption, color = Palette.muted)

/**
 * Una parte en una línea, como «La más cerca» de Progreso: al tocarla, su misma tarjeta se abre y lo enseña dentro. Antes salía
 * en un bloque suelto debajo y no se veía de qué era (Gabriel, 2026-12-31). Con
 * [startOpen] se llega a ella desde otra pantalla (un widget de Hoy, R3a P2): se abre y se desplaza a la vista.
 */
@Composable
fun Fold(title: String, line: String?, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(startOpen) { if (startOpen) { open = true; view.bringIntoView() } }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).clip(RoundedCornerShape(Radius.card)).background(Palette.surface)) {
        Row(Modifier.clickable(role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "abierto" else "cerrado" }.padding(Space.screenX),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = Type.body, fontWeight = FontWeight.Bold)
                line?.let { Secondary(it) }
            }
            RowChevron(open)
        }
        if (open) CompositionLocalProvider(LocalInCard provides true) {
            Column(Modifier.padding(start = Space.screenX, end = Space.screenX, bottom = Space.screenX), Arrangement.spacedBy(Space.cards)) { content() }
        }
    }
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
    // El aviso va dentro de la hoja: es otra ventana y el del Scaffold raíz quedaría debajo (y del teclado)
    val notices = LocalNotices.current
    if (notices != null) DisposableEffect(notices) { notices.sheets++; onDispose { notices.sheets-- } }
    ModalBottomSheet(onDismissRequest = { if (dirty) asking = true else close() }, sheetState = state,
        containerColor = Palette.surface) {
        // Encima y abajo del todo de la hoja, no tras su contenido: con la hoja alta caería fuera de la vista
        Box(Modifier.fillMaxWidth()) { Column(content = content); if (notices != null) NoticeHost(notices, inSheet = true, Modifier.align(Alignment.BottomCenter)) }
    }
    if (asking) AlertDialog(onDismissRequest = { asking = false }, containerColor = Palette.surface,
        title = { Text("¿Descartar los cambios?") },
        confirmButton = { TextButton(onClick = { asking = false; close() }) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = { asking = false; scope.launch { state.show() } }) { Text("Seguir editando") } })
}
