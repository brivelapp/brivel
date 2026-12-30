package app.brivel.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.CalendarDay
import app.brivel.app.CalendarWeek
import app.brivel.app.PlanWeek
import app.brivel.app.WEEKDAY_SHORT
import app.brivel.app.dateLabel
import app.brivel.app.systemToday
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/**
 * Calendario mensual: el pasado muestra lo que hiciste de verdad y el futuro, el plan; el día elegido, debajo (punto 4 de
 * la revisión). La subpantalla «plan» es el plan entero (decisión 10 del director); otra es un día que llega elegido («Esta
 * semana» de Hoy, R3a P2), y atrás vuelve a Hoy.
 */
@Composable
fun CalendarTab(app: BrivelApp, version: Int, act: Act, nav: Nav) {
    val page = nav.shownPage(Tab.CALENDARIO)
    if (page == "plan") return PlanWeeks(app, version, nav::back)
    val keep = rememberSaveableStateHolder()  // el mes sigue igual al volver del plan entero (UX-R10a-002)
    keep.SaveableStateProvider("month") { key(page) { Month(app, version, act, nav, page) } }
}

@Composable
private fun Month(app: BrivelApp, version: Int, act: Act, nav: Nav, entry: String?) {
    val now = remember { systemToday() }
    // Una dirección de fuera (brivel://calendario/…, de una notificación) puede no ser una fecha: entonces, hoy
    val start = remember(entry) { entry?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: now }
    var year by rememberSaveable { mutableIntStateOf(start.year) }
    var month by rememberSaveable { mutableIntStateOf(start.month.number) }
    val screen = remember(version, year, month) { app.month(year, month) }
    var selected by rememberSaveable { mutableStateOf(start.toString()) }  // el día elegido se ve debajo del mes; hoy al abrir

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY), verticalArrangement = Arrangement.spacedBy(Space.cards)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (month == 1) { month = 12; year -= 1 } else month -= 1 }) { Glyph(R.drawable.ic_chevron_left, label = "Mes anterior") }
            Text(screen.title, fontSize = Type.screenTitle, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (month == 12) { month = 1; year += 1 } else month += 1 }) { Glyph(R.drawable.ic_chevron_right, label = "Mes siguiente") }
        }
        WholePlan(app, version) { nav.open(Tab.CALENDARIO, "plan") }
        Row {
            listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEach {
                Text(WEEKDAY_SHORT[it]!!, color = Palette.muted, fontSize = Type.caption, modifier = Modifier.weight(1f).padding(start = Space.text))
            }
        }
        for (week in screen.weeks) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                week.forEach { d -> DayCell(d, d.date == selected, Modifier.weight(1f)) { selected = d.date } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.text)) {
            Glyph(R.drawable.ic_sport_running, 16.dp, Palette.muted)
            Text("planificada", fontSize = Type.label, color = Palette.muted)
            Spacer(Modifier.width(8.dp))
            Glyph(R.drawable.ic_check, 16.dp, Palette.ok)
            Text("hecha", fontSize = Type.label, color = Palette.muted)
        }
        WeekCard(app, act, remember(version, selected) { app.calendarWeek(selected) }, selected) { selected = it }
        val day = remember(version, selected) { app.day(selected) }
        Text(dateLabel(selected), fontSize = Type.title, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = Space.row))
        // Lo hecho que no cuenta por ninguna sesión del plan: la misma tarjeta que la planificada, y se abre
        screen.weeks.flatten().firstOrNull { it.date == selected }?.done?.filter { it.outside }?.forEach { DoneCard(app, act, it) }
        key(selected) { DayContent(app, day, act, nav, today = day.isToday) }  // sin arrastrar lo abierto de otro día
        Spacer(Modifier.height(24.dp))
    }
}

/** El plan entero en una línea, que el núcleo da sin calcular el plan (R3a P8 A); semana a semana, en su subpantalla. */
@Composable
private fun WholePlan(app: BrivelApp, version: Int, open: () -> Unit) {
    val subtitle = remember(version) { app.planSubtitle() } ?: return
    // Una fila encima del mes: debajo quedaba tras toda la semana (Gabriel, 2026-12-30)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(Palette.surface).clickable(role = Role.Button, onClick = open)
        .padding(horizontal = Space.screenX, vertical = Space.group), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { SectionTitle("El plan entero"); Secondary(subtitle) }
        RowChevron()
    }
}

/**
 * La semana del día elegido, debajo del mes (opción C; Gabriel, 2026-12-30): tocar un día lo abre debajo, y cada sesión que
 * se puede mover lleva «Mover» a la vista. Los textos son del núcleo (CalendarWeek.kt).
 */
@Composable
private fun WeekCard(app: BrivelApp, act: Act, week: CalendarWeek, selected: String, pick: (String) -> Unit) = Module {
    var moving by rememberSaveable { mutableStateOf<String?>(null) }  // «fecha|hueco» de la sesión que se mueve
    val title = remember { FocusRequester() }
    val big = LocalDensity.current.fontScale >= 1.5f
    Text(week.title, fontSize = Type.headline, fontWeight = FontWeight.Bold, modifier = Modifier.focusRequester(title).focusable().semantics { heading() })
    if (week.totals.isNotEmpty()) Secondary(week.totals)
    Column {
        week.days.forEach { d ->
            val on = d.date == selected
            @Composable fun sessions() {
                if (d.sessions.isEmpty()) Secondary(d.empty)
                d.sessions.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                        if (s.done) Glyph(R.drawable.ic_check, 16.dp, Palette.ok, label = "Hecha") else Glyph(sportIcon(s.sport), 16.dp, Palette.muted)
                        Column { Text(s.title, fontSize = Type.body, fontWeight = FontWeight.SemiBold); Secondary(s.detail) }
                    }
                }
            }
            @Composable fun label() = Text(d.label, Modifier.widthIn(min = 56.dp).semantics { contentDescription = d.spoken }, fontSize = Type.label, softWrap = false,
                color = if (d.isToday && !on) Palette.ok else if (d.isToday) Palette.text else Palette.muted,  // el verde sobre okSoft se queda en 4,4:1
                fontWeight = if (d.isToday) FontWeight.Bold else FontWeight.Normal)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(if (on) Palette.okSoft else Palette.surface)
                .selectable(on, role = Role.Button) { pick(d.date) }.heightIn(min = Target.min).padding(horizontal = Space.row, vertical = Space.tight),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                // Con letra muy grande, el día encima: al lado aplastaba el nombre de la sesión
                if (big) Column(Modifier.weight(1f)) { label(); sessions() }
                else { label(); Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.tight)) { sessions() } }
                Column { d.sessions.filter { it.movable }.forEach { s ->
                    ActionButton(onClick = { moving = "${d.date}|${s.slot}" }, Modifier.semantics { contentDescription = "Mover ${s.title}, ${d.spoken}" },
                        container = if (on) Palette.surface else Palette.chip) { ActionText("Mover") }
                } }
            }
        }
    }
    moving?.let { m -> MoveSheet(app, act, m.substringBefore("|"), m.substringAfter("|"), close = { moving = null }) { title } }
}

/** El plan entero de un vistazo: cada semana hasta la carrera (o lo que queda del bloque) con su fase y su carga. */
@Composable
private fun PlanWeeks(app: BrivelApp, version: Int, back: () -> Unit) = SubScreen("El plan entero", back) {
    val plan = remember(version) { app.planOverview() } ?: return@SubScreen  // solo aquí: cuesta semanas de plan
    Secondary(plan.subtitle)
    Module {
        // Cada semana: título y horas arriba, la fase y el detalle debajo. Con todo en una línea al lado de las horas, la
        // letra grande lo dejaba en una columna de una palabra. Si un título no cabe con sus horas, en todas las semanas
        // las horas van debajo del título, para que no queden unas a la derecha y otras debajo
        val width = rememberTextWidth()
        val titleStyle = LocalTextStyle.current.copy(fontSize = Type.body, fontWeight = FontWeight.Bold)
        val hoursStyle = LocalTextStyle.current.copy(fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
        fun title(w: PlanWeek) = if (w.isCurrent) "Esta semana" else "Semana del ${w.title}"
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val below = plan.weeks.any { width(title(it), titleStyle) + 10.dp + width(it.time, hoursStyle) > maxWidth }
            Column(verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
                plan.weeks.forEach { w ->
                    Column {
                        val hoursText = @Composable { Text(w.time, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold, softWrap = false) }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(title(w), Modifier.weight(1f), fontSize = Type.body, fontWeight = if (w.isCurrent) FontWeight.Bold else FontWeight.SemiBold)
                            if (!below) hoursText()
                        }
                        if (below) hoursText()
                        w.phase?.let { Secondary(it) }
                        Source(w.race?.let { "Carrera: $it" } ?: w.key ?: "Solo fuerza")
                    }
                }
            }
        }
        Source("Las semanas que vienen se ajustan a lo que vayas haciendo.")
    }
}

/** Marca de las celdas de día para la verificación de pantallas: en el calendario basta el mínimo de WCAG 2.5.8 (24 dp). */
const val DAY_CELL = "dia-del-calendario"

@Composable
private fun DayCell(d: CalendarDay, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.badge)
    Column(
        // Con letra grande, más alta: el número se cortaba y los iconos no se veían
        modifier.aspectRatio(if (LocalDensity.current.fontScale >= 1.5f) 0.5f else 0.8f).clip(shape)
            .background(if (selected) Palette.okSoft else if (d.inMonth) Palette.surface else Palette.bg)
            .then(if (d.isToday) Modifier.border(2.dp, Palette.ok, shape) else Modifier)
            .clickable(onClick = onClick).testTag(DAY_CELL).padding(Space.tight),
        verticalArrangement = Arrangement.spacedBy(Space.hair),
    ) {
        Text("${d.dayOfMonth}", fontFamily = Mono, fontSize = Type.caption, color = if (d.inMonth) Palette.text else Palette.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {  // fuera de la escala: dos iconos en la celda del día a 320 dp
            d.planned.take(2).forEach { Glyph(sportIcon(it.sport), 14.dp, Palette.muted) }
        }
        val done = d.done.map { it.sport } + d.manual
        if (done.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.ic_check, 14.dp, Palette.ok, label = "Hecha")
            if (done.size > 1) Text("${done.size}", color = Palette.ok, fontSize = Type.caption, fontFamily = Mono)
        }
    }
}

