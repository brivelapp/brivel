package app.brivel.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.BrivelApp
import app.brivel.app.CONNECT_ACTION
import app.brivel.app.CONNECT_TEXT
import app.brivel.app.CONNECT_TITLE
import app.brivel.app.DayView
import app.brivel.app.EDIT_TODAY_DONE
import app.brivel.app.EDIT_TODAY_ENTER
import app.brivel.app.EFFORTS
import app.brivel.app.EFFORT_LABEL
import app.brivel.app.MOVE_SWAP
import app.brivel.app.NO_ROUTINE_ACTION
import app.brivel.app.NO_ROUTINE_TODAY
import app.brivel.app.READINESS_ACTION
import app.brivel.app.Reason
import app.brivel.app.RunToRate
import app.brivel.app.SPORT_LABEL
import app.brivel.app.TEST_FIELDS
import app.brivel.app.TodayFigure
import app.brivel.app.TodayScreen
import app.brivel.app.dateLabel
import app.brivel.app.goalLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayTab(app: BrivelApp, version: Int, act: Act, nav: Nav, openGoal: () -> Unit) {
    val screen = remember(version) { app.todayScreen() }
    val day = screen.day
    // «Detalles ›» abre la sesión entera en su pantalla (la ruta, en Root: Nav.kt); atrás vuelve a Hoy
    val opened = nav.shownPage(Tab.HOY)?.let { slot -> day.items.firstOrNull { it.slot == slot } }
    var editing by rememberSaveable { mutableStateOf(false) }  // «Editar Hoy»: sobrevive a girar la pantalla
    val editButton = remember { FocusRequester() }
    BackHandler(editing) { editing = false }  // el atrás cierra el modo, nunca la app (d2, UX-R10a-010)
    val keep = rememberSaveableStateHolder()  // la raíz sigue igual al volver de una subpantalla (UX-R10a-002)
    if (opened != null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY),
            verticalArrangement = Arrangement.spacedBy(Space.cards)) {
            ScreenTitle(opened.title, leading = { BackButton("Volver a Hoy", nav::back) })
            DayContent(app, day, act, nav, today = true, only = opened.slot)
            Spacer(Modifier.height(24.dp))
        }
        return
    }
    val big = LocalDensity.current.fontScale >= 1.5f  // letra muy grande: el check-in baja bajo la sesión (R1, cambio 2)
    val invite = rememberConnectInvite(app, version)
    val add = remember { FocusRequester() }  // «Cerrar» quita la invitación: el foco sigue en «Añadir a Hoy» (regla de T2)
    keep.SaveableStateProvider("root") { Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY),
        verticalArrangement = Arrangement.spacedBy(Space.cards),
    ) {
        ScreenTitle("Hoy", subtitle = screen.dateLabel, trailing = {
            TextButton(onClick = { editing = !editing }, Modifier.heightIn(min = Target.min).focusRequester(editButton)) {
                LinkText(if (editing) EDIT_TODAY_DONE else EDIT_TODAY_ENTER)
            }
        })
        // El objetivo vive en un solo sitio, Perfil › Objetivo (decisión 7 de Gabriel, 2026-12-09): esta línea lleva allí
        screen.goalLine?.let { goal ->
            Row(Modifier.heightIn(min = Target.min).clickable(role = Role.Button) { nav.openWeb("/perfil/objetivo") },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                Box(Modifier.weight(1f, fill = false)) { Secondary(goal) }
                Glyph(R.drawable.ic_chevron_right, 18.dp, Palette.muted)
            }
        }
        if (screen.noPlan) TextButton(onClick = openGoal) { LinkText("Quiero un plan de Brivel") }
        if (screen.goalFinished) {
            Module {
                SectionTitle("Tu carrera ya pasó")
                Secondary("¿Qué quieres ahora? Otra carrera, mantener la forma o descansar unos días.")
                PrimaryButton("Elegir objetivo", onClick = openGoal)
            }
        }
        // «Tu cuerpo hoy»: el porqué de la sesión y, si falta el dato de hoy, las tres preguntas aquí mismo (R3a P1, opción B)
        if (screen.stateTitle.isNotEmpty()) StateCard(screen.tone, screen.stateTitle, screen.stateDetail, screen.garminNote, screen.why) {
            if (!big) CheckIn(act, screen, below = false)
        }
        Figures(screen.figures)
        screen.rateRun?.let { RateRun(app, act, it) }
        if (screen.noPlan && day.items.isEmpty()) NoRoutineToday(app, screen.nextRoutine, version, act)
        if (day.items.isEmpty()) DayContent(app, day, act, nav, today = true)
        else day.items.forEach { CompactSession(app, day, it, screen.briefs[it.slot], act) { nav.open(Tab.HOY, it.slot) } }
        // Lo hecho hoy que no cuenta por ninguna sesión: la misma tarjeta que la planificada, con su detalle
        screen.outside.forEach { DoneCard(app, act, it, compact = true) }
        if (big && screen.stateTitle.isNotEmpty()) CheckIn(act, screen, below = true)
        // La única invitación a conectar de Hoy, debajo de la sesión para no moverla; cerrada, no vuelve (decisión 7)
        if (invite) Callout(CONNECT_TITLE, CONNECT_TEXT, CONNECT_ACTION, onAction = { nav.openWeb(app.connectRoute) },
            close = { act.run(next = add) { app.closeConnectInvite() } })
        // Widgets (TodayWidgets.kt): la semana de serie y los que se añadan
        TodayWidgets(app, version, act, screen, nav, add, editing, editButton)
        Spacer(Modifier.height(24.dp))
    } }
}

/**
 * El check-in de «Tu cuerpo hoy» (R3a P1, opción B): sin datos de cómo has dormido, para qué sirven las tres preguntas y
 * «Responder 3 preguntas»; respondidas, lo respondido y «Cambiar mis respuestas», que parte de ahí (UX-R03A-012). El texto
 * de cada caso sale del núcleo (readinessNote), sin «ajustado» si nada lo ajustó. [below]: con letra muy grande va bajo la
 * sesión y, sin responder, en una sola línea, para que la sesión no baje de la pantalla (R1).
 */
@Composable
private fun CheckIn(act: Act, screen: TodayScreen, below: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    var sleep by rememberSaveable { mutableIntStateOf(3) }
    var energy by rememberSaveable { mutableIntStateOf(3) }
    var soreness by rememberSaveable { mutableIntStateOf(3) }
    val answered = screen.readinessAnswers
    val link = if (below) Color.Unspecified else Palette.text  // en la tarjeta teñida, el verde no llega a 4,5:1 (R9)
    fun start() {
        sleep = answered?.sleep ?: 3; energy = answered?.energy ?: 3; soreness = answered?.soreness ?: 3
        open = true
    }
    when {
        open -> {
            for ((label, value, set) in listOf(
                Triple("Sueño", sleep) { v: Int -> sleep = v },
                Triple("Energía", energy) { v: Int -> energy = v },
                Triple("Agujetas o molestias", soreness) { v: Int -> soreness = v },
            )) {
                Text(label, fontSize = Type.secondary)
                Segmented(RATINGS, value.toString()) { set(it.toInt()) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.inCard), itemVerticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Ajustar hoy") { open = false; act.run { act.app.answerReadiness(sleep, energy, soreness) } }
                SecondaryButton("Cancelar", container = Palette.surface) { open = false }
            }
        }
        below && screen.askReadiness -> TextButton(onClick = { start() }) {
            LinkText(READINESS_ACTION, color = link)
        }
        else -> {
            if (screen.readinessNote.isNotEmpty()) Secondary(screen.readinessNote, Palette.text)
            if (screen.askReadiness) SecondaryButton(READINESS_ACTION, Modifier.fillMaxWidth(), container = Palette.surface) { start() }
            else if (answered != null) TextButton(onClick = { start() }) { LinkText("Cambiar mis respuestas", color = link) }
        }
    }
}

/** La semana en tres cifras (Gabriel, 2026-12-29): cardio, fuerza y qué toca mañana; las escribe el núcleo. */
@Composable
private fun Figures(figures: List<TodayFigure>) {
    @Composable fun tile(f: TodayFigure, m: Modifier) = Column(m.clip(RoundedCornerShape(Radius.inset)).background(Palette.surface)
        .padding(Space.inCard).clearAndSetSemantics { contentDescription = f.spoken },
        verticalArrangement = Arrangement.spacedBy(Space.hair)) {
        Text(f.label, fontSize = Type.caption, color = Palette.muted)
        Text(f.value, fontSize = Type.headline, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
        Text(f.note, fontSize = Type.caption, color = Palette.muted)
    }
    if (figures.isEmpty()) return
    // En fila si a cada una le cabe su palabra más larga («Descanso» se partía a 360 dp); si no, una debajo de otra
    val width = rememberTextWidth()
    val style = LocalTextStyle.current.copy(fontSize = Type.headline, fontWeight = FontWeight.Bold)
    val longest = figures.flatMap { it.value.split(" ") }.maxOf { width(it, style) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = (maxWidth - Space.row * (figures.size - 1)) / figures.size - Space.inCard * 2
        // Apiladas, cada una en su línea y en una sola tarjeta: si no, empujaban la sesión fuera de la pantalla
        if (longest > room) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.surface).padding(Space.inCard),
            verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            figures.forEach { f ->
                TitleRow {
                    Text(f.label, fontSize = Type.secondary, color = Palette.muted, modifier = Modifier.semantics { contentDescription = f.spoken })
                    Text(if (f.note.startsWith("de ")) "${f.value} ${f.note}" else f.value, fontSize = Type.body, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clearAndSetSemantics {})
                }
            }
        }
        else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.row)) { figures.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) } }
    }
}

// Del 1 al 5, con el mismo selector que el Perfil
private val RATINGS = (1..5).map { n -> "$n" to when (n) { 1 -> "1 mal"; 5 -> "5 bien"; else -> "$n" } }

/** «¿Tienes reloj?» (decisión 7): la del núcleo y, en Android, sin ningún permiso de Health Connect concedido. */
@Composable
private fun rememberConnectInvite(app: BrivelApp, version: Int): Boolean {
    val context = LocalContext.current
    // Al entrar en Hoy (no en cada cambio: es una llamada a otra app). Si Health Connect no responde, como sin permiso: la
    // invitación lleva a su pantalla, que lo explica
    val granted by produceState(false) { value = runCatching { HealthConnectReader(context).granted().isNotEmpty() }.getOrDefault(false) }
    return remember(version) { app.connectInvite } && !granted
}

/** El resultado de un test de campo (TEST_FIELDS): con él, cada sesión lleva su ritmo, sus vatios o su pulso. */
@Composable
private fun TestResult(app: BrivelApp, act: Act, date: String, kind: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var main by rememberSaveable { mutableStateOf("") }
    var hr by rememberSaveable { mutableStateOf("") }
    val (mainLabel, hrLabel) = TEST_FIELDS.getValue(kind)
    PrimaryButton("Apuntar el resultado", Modifier.fillMaxWidth()) { main = ""; hr = ""; open = true }
    if (open) AlertDialog(onDismissRequest = { open = false }, containerColor = Palette.surface,
        title = { Text("Resultado del test") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
                OutlinedTextField(main, { main = it }, label = { Text(mainLabel) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                hrLabel?.let { OutlinedTextField(hr, { v -> hr = v.filter { it.isDigit() } }, label = { Text(it) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
            }
        },
        confirmButton = { TextButton(onClick = {
            act.run("Hecho: tus sesiones ya llevan cifras") { app.saveTestResult(date, kind, main, hr.ifBlank { null }); open = false }
        }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } })
}

/** Quien empieza: cómo fue su última carrera. Con las fáciles, Brivel aprende su ritmo suave (sin test). */
@Composable
private fun RateRun(app: BrivelApp, act: Act, run: RunToRate) = Module {
    SectionTitle(run.question)
    run.source?.let { Source(it) }  // «Garmin [modelo]» bajo el título (normas de marca de Garmin)
    Text(run.detail, fontFamily = Mono, fontSize = Type.body)
    ChipRow {
        EFFORTS.forEach { e -> SecondaryButton(EFFORT_LABEL.getValue(e)) { act.run { act.show(app.rateRun(run.id, e)) } } }
    }
    Secondary(run.note)
}

/** Sin plan y sin rutina hoy: la próxima, tus rutinas para hacer una hoy o «Entrenar sin rutina»; sin rutinas, crear la primera. */
@Composable
private fun NoRoutineToday(app: BrivelApp, next: String?, version: Int, act: Act) {
    val routines = remember(version) { app.routines }
    fun start(id: String?) = act.run { act.openStrength(app.startWorkout(id).date) }
    Module {
        if (routines.isEmpty()) {
            Text("Empieza por tu rutina", fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold)
            Secondary("Apunta sus ejercicios y los días que la haces. Esos días te saldrá aquí, lista para empezar, y Brivel guardará cada serie.")
            PrimaryButton("Crear mi rutina", Modifier.fillMaxWidth()) { act.openRoutine("") }  // el editor, no Entrenar: dos toques menos (R3b C3)
            SecondaryButton(NO_ROUTINE_ACTION, Modifier.fillMaxWidth()) { start(null) }
        } else {
            Text("Hoy no te toca rutina", fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold)
            next?.let { Secondary("$it. $NO_ROUTINE_TODAY") }
            routines.forEach { r -> TonalButton(onClick = { start(r.id) }, modifier = Modifier.fillMaxWidth()) { Text("Hacer «${r.name}» hoy") } }
            SecondaryButton(NO_ROUTINE_ACTION, Modifier.fillMaxWidth()) { start(null) }
        }
    }
}

/** Las sesiones de un día con sus acciones: hecha, cambiar de deporte, enviar al reloj, moverla, hoy no puedo. */
@Composable
fun DayContent(app: BrivelApp, day: DayView, act: Act, nav: Nav, today: Boolean, only: String? = null) {
    // En Hoy la tarjeta de estado ya dice que descansas: aquí solo lo que se puede hacer
    val changeable = app.canChangeDay(day.date)
    val after = remember { FocusRequester() }  // movida la sesión a otro día, el foco sigue en lo que queda de este (regla de T2)
    if (day.items.isEmpty() && (!today || changeable)) {
        Module {
            if (!today) SectionTitle("Descanso")
            if (!today) day.note?.let { Secondary(it) }
            if (changeable) {
                SecondaryButton(if (today) "Prefiero entrenar hoy" else "Prefiero entrenar este día", Modifier.focusRequester(after)) {
                    act.run { app.changeDay(day.date, app.minutesToTrain(day)) }
                }
            }
        }
    }
    for (item in day.items.filter { only == null || it.slot == only }) {
        val done = item.slot in day.doneSports || item.sport in day.doneSports
        SessionCard(app, act, item, done) {
            var open by rememberSaveable { mutableStateOf(false) }
            val swap = remember { FocusRequester() }  // «La he hecho» y «No la hice», en el mismo sitio: el foco pasa de uno al otro
            val canChange = !done && !day.isPast && item.alternatives.isNotEmpty()
            // En flujo: con letra grande, «Empezar» se partía letra a letra al lado de «La he hecho»
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.inCard), verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
                if (item.isStrength && (day.isPast || today)) {
                    // Apuntar las series ya la cuenta como hecha
                    PrimaryButton(app.strengthAction(day.date), Modifier.weight(1f)) { act.openStrength(day.date) }  // «Seguir · 1 de 5 series» (R3b C7)
                    if (!done) SecondaryButton("La he hecho", Modifier.focusRequester(swap)) { act.run(next = swap) { app.markDone(day.date, item.sport) } }
                } else if (!done && (day.isPast || today)) {
                    PrimaryButton("La he hecho", Modifier.weight(1f).focusRequester(swap)) { act.run(next = swap) { app.markDone(day.date, item.sport) } }
                }
                // El camino sin prisa para quitar «La he hecho», además del «Deshacer» del aviso (R4 P-02)
                if (done && app.isMarkedDone(day.date, item.sport)) {
                    TextButton(onClick = { act.run(next = swap) { app.unmarkDone(day.date, item.sport) } }, Modifier.focusRequester(swap)) { LinkText("No la hice") }
                }
                if (canChange) SecondaryButton(if (open) "Cerrar" else "Cambiar") { open = !open }
            }
            if (open) item.alternatives.forEach { alt ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SportBadge(alt.sport, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("${alt.title} · ${alt.durationMin} min", modifier = Modifier.weight(1f), fontSize = Type.secondary)
                    TextButton(onClick = { act.run { app.chooseAlternative(day.date, item.slot, alt.sport) } }) { LinkText("Haré esta") }
                }
            }
            if (today && !done) SendToWatch(app, act, item.sport, nav)
            item.testKind?.takeIf { today || day.isPast }?.let { TestResult(app, act, day.date, it) }
            if (item.chosen) TextButton(onClick = { act.run { app.clearChoice(day.date) } }) { LinkText("Volver a la planificada") }
            item.movedFrom?.let { Secondary("La has movido aquí desde el ${dateLabel(it).lowercase()}.") }
            // La hoja dice también por qué no se puede elegir un día (UX-R01-008): sale aunque no quede ninguno
            var moving by rememberSaveable { mutableStateOf(false) }
            val move = remember { FocusRequester() }
            if (!done && !day.isPast) TextButton(onClick = { moving = true }, Modifier.focusRequester(move)) { LinkText("Moverla a otro día") }
            if (moving) MoveSheet(app, act, day.date, item.slot, close = { moving = false }) { swap -> if (swap) move else after }
        }
    }
    day.matches.forEach { ReasonRow(Reason(it.text, null), if (it.counts) Palette.ok else Palette.caution) }
    if (!today || day.adjustments.isNotEmpty()) day.reasons.forEach { ReasonRow(it, Palette.ok) }  // en Hoy, sin ajuste, ya van en la tarjeta de estado
    if (changeable && day.items.isNotEmpty()) {
        TextButton(onClick = { act.run { app.changeDay(day.date, 0) } }, Modifier.focusRequester(after)) {
            LinkText(if (today) "Hoy no puedo entrenar" else "Este día no puedo entrenar", color = Palette.muted)
        }
    }
}

/**
 * La hoja «Mover» (R3a P4; decisión 10 del director): todos los días que quedan de la semana, también los ocupados por otra
 * sesión del mismo hueco («Intercambiar») y, sin botón y con su motivo, los que no se pueden elegir. Lo que hace lo dice el
 * aviso del núcleo, con «Deshacer» (T2). [next]: adónde va el foco al cerrarla (tras intercambiar, a «Moverla a otro día»
 * de la que llega; tras mover, a lo que queda del día).
 */
@Composable
private fun MoveSheet(app: BrivelApp, act: Act, date: String, slot: String, close: () -> Unit, next: (swap: Boolean) -> FocusRequester) {
    val sheet = remember(date, slot) { app.moveSheet(date, slot) }  // solo con la hoja abierta (R3a P8)
    Sheet(close) {
        val title = remember { FocusRequester() }
        LaunchedEffect(Unit) { title.requestFocus() }  // el lector y el teclado empiezan por lo que se mueve (R9)
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = Space.screenX, end = Space.screenX, bottom = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sheet.title, Modifier.weight(1f).focusRequester(title).focusable().semantics { heading() },
                    fontSize = Type.cardTitle, fontWeight = FontWeight.Bold)
                SecondaryButton("Cancelar", onClick = close)
            }
            Secondary(sheet.text)
            // Una fila, una acción a la derecha (R6); sin acción, sin botón y con su motivo, no solo el color (R9)
            sheet.days.forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                    Column(Modifier.weight(1f)) {
                        Text(d.day, fontSize = Type.body, fontWeight = FontWeight.SemiBold, color = if (d.action == null) Palette.muted else Palette.text)
                        Secondary(d.note)
                    }
                    d.action?.let { a ->
                        TextButton(onClick = { close(); act.run(next = next(a == MOVE_SWAP)) { app.moveSession(date, slot, d.date) } },
                            Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$a: ${d.day}" }) { LinkText(a) }
                    }
                }
            }
        }
    }
}

/** La sesión de hoy, compacta: lo de cada día aquí y el resto en «Detalles ›» (como CompactSession de la web). */
@Composable
private fun CompactSession(app: BrivelApp, day: DayView, item: app.brivel.app.PlanItem, brief: String?, act: Act, open: () -> Unit) {
    val done = item.slot in day.doneSports || item.sport in day.doneSports
    val details = remember { FocusRequester() }  // «La he hecho» desaparece al pulsarlo: el foco pasa a «Detalles ›» (R4 P-08)
    Module(accent = if (done) Palette.ok else null) {
        CardHead(item.sport, SPORT_LABEL[item.sport] ?: "", done, item.doneMin ?: item.durationMin, check = false, title = item.title)
        Secondary(brief ?: item.doneDetail ?: item.target ?: item.hint)
        if (item.chosen) Secondary("Elegida por ti")
        item.doneNote?.let { Secondary(it) }
        if (item.isStrength) PrimaryButton(app.strengthAction(day.date), Modifier.fillMaxWidth()) { act.openStrength(day.date) }  // a medias, «Seguir · 1 de 5 series» (R3b C7)
        // En flujo: con letra grande, «Detalles ›» se partía en «De-talles» al lado de «La he hecho»; ahora baja entero
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // 48 dp, no los 40 de TextButton: abajo, junto a la barra de pestañas, su zona de toque chocaba con ella
            if (!done) TextButton(onClick = { act.run(next = details) { app.markDone(day.date, item.sport) } }, Modifier.heightIn(min = Target.min)) { LinkText("La he hecho") }
            if (!done) SendToWatch(app, act, item.sport)  // a la vista, con un toque (R3a P7)
            TextButton(onClick = open, Modifier.heightIn(min = Target.min).focusRequester(details)) { LinkText("Detalles"); Glyph(R.drawable.ic_chevron_right, 18.dp, tint = Palette.ok) }
        }
    }
}
