package app.brivel.android

// Hoy a gusto de cada uno (decidido el 2026-11-23), como Widgets.tsx y TodayWidgets.swift: debajo de la sesión, widgets
// medios (dos por fila) o anchos. Mantener pulsado o «⋯» abren su menú: Medio, Ancho y Quitar de Hoy (opción B).
// Ordenar vive solo en «Editar Hoy» (d2, 2026-12-09): Subir y Bajar de 48 dp siempre a la vista, el tamaño dibujado y
// Quitar de Hoy; el atrás del sistema cierra el modo (BackHandler en TodayTab). «Añadir a Hoy» enseña los dos tamaños
// antes de ponerlo (opción C). El orden es de este móvil. Tocar su título abre su sitio (R3a P2, R4 P-11: el gesto es un
// atajo, nunca el único camino) y el atrás vuelve a Hoy.

import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import app.brivel.app.EDIT_TODAY_CLOSED
import app.brivel.app.EDIT_TODAY_OPENED
import app.brivel.app.WIDGET_REMOVE
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.Reason
import app.brivel.app.TodayScreen
import app.brivel.app.WidgetView

/**
 * [add]: el foco de «Añadir a Hoy», adonde va al cerrar lo que hay encima («¿Tienes reloj?») o al quitar el último.
 * [editing]: «Editar Hoy» (lo abre y lo cierra TodayTab con su cabecera y el atrás); [editButton]: adonde vuelve el foco al salir.
 */
@Composable
fun TodayWidgets(app: BrivelApp, version: Int, act: Act, screen: TodayScreen, nav: Nav, add: FocusRequester,
                 editing: Boolean, editButton: FocusRequester) {
    val widgets = remember(version) { app.todayWidgets() }
    var adding by rememberSaveable { mutableStateOf(false) }
    // Lo que oye el lector de pantalla: el modo abierto o cerrado y la posición tras cada movimiento («Sueño, ahora 2.º de 4»)
    var said by rememberSaveable { mutableStateOf("") }
    var wasEditing by rememberSaveable { mutableStateOf(editing) }
    LaunchedEffect(editing) {
        if (editing != wasEditing) {
            said = if (editing) EDIT_TODAY_OPENED else EDIT_TODAY_CLOSED
            if (!editing) runCatching { editButton.requestFocus() }  // al salir, el foco vuelve a «Editar»
            wasEditing = editing
        }
    }
    // El «⋯» de cada widget y, tras el último, «Añadir a Hoy»: al quitar uno, el foco pasa al siguiente (R4 P-08)
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val heights = remember { mutableMapOf<String, Int>() }  // lo que mide cada tarjeta, para saber cuándo el arrastre pasa a la vecina
    val focus = { i: Int -> widgets.getOrNull(i)?.let { requesters.getOrPut(it.key) { FocusRequester() } } ?: add }
    // Con letra muy grande, dos por fila no caben: cada uno a lo ancho (regla de tamaños del 2026-11-18)
    val pairs = LocalDensity.current.fontScale < 1.5f && !editing  // editando, uno por fila: la lista que se mueve
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { adding = true }, Modifier.heightIn(min = Target.min).focusRequester(focus(widgets.size))) { LinkText("Añadir a Hoy") }
    }
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said })
    if (widgets.isEmpty()) Secondary("Sin widgets. Con «Añadir a Hoy» pones los que quieras.")
    // Filas: un ancho solo; dos medios seguidos, juntos
    var i = 0
    while (i < widgets.size) {
        val w = widgets[i]
        val next = widgets.getOrNull(i + 1)
        if (!w.wide && pairs && next != null && !next.wide) {
            val first = i
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                Box(Modifier.weight(1f).fillMaxHeight()) { WidgetCard(app, act, screen, nav, w, first, widgets.size, editing, focus, heights) { said = it } }
                Box(Modifier.weight(1f).fillMaxHeight()) { WidgetCard(app, act, screen, nav, next, first + 1, widgets.size, editing, focus, heights) { said = it } }
            }
            i += 2
        } else {
            val at = i
            if (!w.wide && pairs) Row(horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                Box(Modifier.weight(1f)) { WidgetCard(app, act, screen, nav, w, at, widgets.size, editing, focus, heights) { said = it } }
                Spacer(Modifier.weight(1f))
            } else key(w.key) {  // la tarjeta lleva su estado al moverse: el arrastre no se corta al cambiar de sitio
                WidgetCard(app, act, screen, nav, w, at, widgets.size, editing, focus, heights) { said = it }
            }
            i++
        }
    }
    if (adding) AddWidgetSheet(app, act) { adding = false }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun WidgetCard(app: BrivelApp, act: Act, screen: TodayScreen, nav: Nav, w: WidgetView, index: Int, count: Int,
                       editing: Boolean, focus: (Int) -> FocusRequester, heights: MutableMap<String, Int>, say: (String) -> Unit) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }  // no se guarda: el gesto en curso, cuánto se ha arrastrado desde donde está ahora
    val gap = with(LocalDensity.current) { Space.cards.toPx() }
    Box(Modifier.fillMaxHeight().onSizeChanged { heights[w.key] = it.height }
        .graphicsLayer { translationY = drag; shadowElevation = if (drag != 0f) 24f else 0f }.zIndex(if (drag != 0f) 1f else 0f)) {
        // La tarjeta no es un botón (un toque que no hace nada, UX-R09-002): mantenerla pulsada abre el menú, y su texto se
        // lee junto (valor y detalle). El botón es el título, con su chevron; «⋯» va aparte, sin anidar controles (R9, R10i)
        Module(Modifier.fillMaxHeight()
            .then(if (editing) Modifier.border(2.dp, Palette.muted, RoundedCornerShape(Radius.card))
                else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { menu = true }) })
            .then(if (!editing) Modifier else Modifier.pointerInput(w.key) {
                // Mantener pulsado y arrastrar: al pasar la mitad de la vecina se cambian, y cada cambio se guarda y se anuncia
                detectDragGesturesAfterLongPress(onDragEnd = { drag = 0f }, onDragCancel = { drag = 0f }) { change, dy ->
                    change.consume()
                    drag += dy.y
                    val keys = app.widgetSlots.map { it.key }
                    val at = keys.indexOf(w.key)
                    val to = if (drag > 0) at + 1 else at - 1
                    val room = (heights[keys.getOrNull(to)] ?: return@detectDragGesturesAfterLongPress) + gap
                    if (to in keys.indices && kotlin.math.abs(drag) > room / 2) {
                        act.run { app.moveWidget(w.key, to) }
                        say(app.widgetPositionAnnouncement(w.key, to))
                        drag -= if (to > at) room else -room
                    }
                }
            })
            .semantics(mergeDescendants = true) {}) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val target = w.target?.takeIf { !editing }
                Box(Modifier.weight(1f)) {
                    if (target == null) Text(w.title, fontSize = Type.body, fontWeight = FontWeight.Bold)
                    // Mantenerlo pulsado abre el menú y, al soltar, no abre además su sitio (combinedClickable)
                    else Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.badge))
                        .combinedClickable(role = Role.Button, onClick = { nav.openWeb(target) }, onLongClick = { menu = true },
                            onLongClickLabel = "Opciones de ${w.title}"), verticalAlignment = Alignment.CenterVertically) {
                        // Un nombre largo («Variabilidad del pulso») se parte y deja sitio al chevron (decisión 5)
                        Text(w.title, Modifier.weight(1f, fill = false), fontSize = Type.body, fontWeight = FontWeight.Bold)
                        RowChevron()
                    }
                }
                if (editing) {
                    // Subir y Bajar, siempre a la vista: la ruta completa sin arrastrar (opción B de R3a P3)
                    val move = { to: Int -> act.run { app.moveWidget(w.key, to) }; say(app.widgetPositionAnnouncement(w.key, to)) }
                    IconButton(onClick = { move(index - 1) }, Modifier.size(Target.min), enabled = index > 0) { Glyph(R.drawable.ic_arrow_up, 22.dp, label = "Subir ${w.title}") }
                    IconButton(onClick = { move(index + 1) }, Modifier.size(Target.min), enabled = index < count - 1) { Glyph(R.drawable.ic_arrow_down, 22.dp, label = "Bajar ${w.title}") }
                } else Box(Modifier.size(Target.min).clip(RoundedCornerShape(Radius.card)).focusRequester(focus(index)).clickable { menu = true }
                    .semantics { contentDescription = "Opciones de ${w.title}" }, contentAlignment = Alignment.Center) {
                    Glyph(R.drawable.ic_ellipsis, 24.dp, tint = Palette.muted)
                }
            }
            when (w.key) {
                "week" -> WeekWidget(screen, w.wide)
                else -> ValueWidget(w, if (editing) null else w.target?.let { t -> { nav.openWeb(t) } })
            }
            if (editing) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.inCard),
                itemVerticalAlignment = Alignment.CenterVertically) {
                // El tamaño, dibujado y sin escribir «Medio» ni «Ancho» (decisión del 2026-11-23); el lector sí los dice
                for (wide in listOf(false, true)) {
                    val on = w.wide == wide
                    Box(Modifier.size(Target.min).clip(RoundedCornerShape(Radius.badge))
                        .border(if (on) 2.dp else 1.dp, if (on) Palette.ok else Palette.chip, RoundedCornerShape(Radius.badge))
                        .selectable(selected = on, role = Role.RadioButton) {
                            if (!on) { act.run { app.setWidgetWide(w.key, wide) }; say("${w.title}: ${if (wide) "ancho" else "medio"}") }
                        }.semantics { contentDescription = if (wide) "Ancho" else "Medio" }, contentAlignment = Alignment.Center) {
                        SizeShape(wide, if (on) Palette.ok else Palette.text)
                    }
                }
                TextButton(onClick = { act.run(next = focus(index + 1)) { app.removeWidget(w.key) } },
                    Modifier.heightIn(min = Target.min).focusRequester(focus(index))) { LinkText(WIDGET_REMOVE, Palette.danger) }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Palette.surface,
            modifier = Modifier.widthIn(min = 220.dp)) {
            for ((wide, label) in listOf(false to "Medio", true to "Ancho")) {
                DropdownMenuItem(
                    text = { Text(label, fontWeight = if (w.wide == wide) FontWeight.Bold else FontWeight.Normal, color = if (w.wide == wide) Palette.ok else Palette.text) },
                    leadingIcon = { SizeShape(wide, if (w.wide == wide) Palette.ok else Palette.text) },
                    trailingIcon = { if (w.wide == wide) Glyph(R.drawable.ic_check, 20.dp, tint = Palette.ok) },
                    onClick = { menu = false; act.run { app.setWidgetWide(w.key, wide) } })
            }
            DropdownMenuItem(text = { Text(WIDGET_REMOVE, color = Palette.danger) },
                onClick = { menu = false; act.run(next = focus(index + 1)) { app.removeWidget(w.key) } })  // el aviso, del núcleo
        }
    }
}

/** Los dos tamaños dibujados: un cuadrado (medio) o un rectángulo largo (ancho). */
@Composable
private fun SizeShape(wide: Boolean, color: androidx.compose.ui.graphics.Color) =
    Box(Modifier.width(if (wide) 30.dp else 14.dp).height(12.dp).border(2.dp, color, RoundedCornerShape(Radius.mark)))

@Composable
private fun ColumnScope.ValueWidget(w: WidgetView, open: (() -> Unit)?) {
    // Sin dato, el texto es el botón que lo arregla: abre la conexión o «Tus medidas» (R8 §P8, UX-R02-012)
    if (w.value == null) {
        if (open == null) Secondary(w.empty ?: "")
        else Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = open), contentAlignment = Alignment.CenterStart) {
            LinkText(w.empty ?: "", Palette.text, Type.secondary)
        }
        return
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(w.value!!, fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold)
        if (w.unit.isNotEmpty()) Text(" ${w.unit}", fontFamily = Mono, fontSize = Type.label, color = Palette.muted)
    }
    w.detail?.let { Secondary(it) }
}

@Composable
private fun ColumnScope.WeekWidget(screen: TodayScreen, wide: Boolean) {
    WeekDots(screen.weekDots)
    // Sin plan, la fuerza hecha frente a los 2 días; con plan, los minutos de cardio y la fuerza hecha
    if (screen.noPlan) {
        Secondary("${screen.strengthDone} de 2 días de fuerza")
        if (screen.strengthDone >= 2) Text("Cumples los 2 días de fuerza", color = Palette.ok, fontSize = Type.secondary, fontWeight = FontWeight.SemiBold)
    } else {
        Secondary("Cardio ${screen.weekDone} de ${screen.weekTarget} min")
        Secondary(screen.strengthLine)
    }
    if (wide) {
        screen.warnings.forEach { ReasonRow(Reason(it, null)) }
        screen.info.forEach { Secondary(it) }
    } else if (screen.warnings.isNotEmpty()) {
        Secondary(if (screen.warnings.size == 1) "1 aviso: ábrelo en ancho" else "${screen.warnings.size} avisos: ábrelo en ancho", Palette.caution)
    }
}

@Composable
private fun AddWidgetSheet(app: BrivelApp, act: Act, close: () -> Unit) {
    var pickedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val choices = remember { app.widgetChoices().filterNot { it.inUse } }
    val picked = choices.firstOrNull { it.key == pickedKey }
    Sheet(close, full = false) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
            val p = picked
            Text(p?.title ?: "Añadir a Hoy", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold)
            when {
                p != null -> {
                    Secondary("${p.description}. Elige el tamaño:")
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                        for ((wide, label, weight) in listOf(Triple(false, "Medio · dos por fila", 1f), Triple(true, "Ancho · toda la fila", 2f))) {
                            Column(Modifier.weight(weight).heightIn(min = 96.dp).clip(RoundedCornerShape(Radius.inset))
                                .border(1.dp, Palette.chip, RoundedCornerShape(Radius.inset))
                                .clickable { close(); act.run("${p.title}: añadido a Hoy") { app.addWidget(p.key, wide) } }
                                .padding(Space.group), verticalArrangement = Arrangement.SpaceBetween) {
                                Text(p.title, fontWeight = FontWeight.Bold)
                                Secondary(label)
                            }
                        }
                    }
                    TextButton(onClick = { pickedKey = null }) { LinkText("Elegir otro") }
                }
                choices.isEmpty() -> Secondary("Ya tienes todos en Hoy.")
                else -> choices.forEach { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.badge)).clickable { pickedKey = c.key }.padding(vertical = Space.row),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, fontWeight = FontWeight.SemiBold)
                            Secondary(c.description)
                        }
                        RowChevron()
                    }
                }
            }
        }
    }
}
