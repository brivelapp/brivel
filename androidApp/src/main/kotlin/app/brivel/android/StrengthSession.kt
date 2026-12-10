package app.brivel.android

import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.Build
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.BrivelApp
import app.brivel.app.FIGURES
import app.brivel.app.LoggedSet
import app.brivel.app.REST_DONE
import app.brivel.app.RestState
import app.brivel.app.restOverText
import app.brivel.app.SET_KINDS
import app.brivel.app.StrengthExercise
import app.brivel.app.kg
import app.brivel.app.secondsText
import app.brivel.app.polylines
import kotlinx.coroutines.delay

// Sesión de fuerza a pantalla completa: Serie (una cada vez, números grandes) y Sesión (toda la sesión en tabla)

private fun amount(e: StrengthExercise, reps: Int) = if (e.timed) secondsText(reps) else "$reps"
private fun weightText(w: Double?) = w?.let { kg(it).removeSuffix(" kg") } ?: "Sin peso"
private fun effort(rir: Int) = if (rir == 0) "Hasta no poder más" else "Termina con $rir en reserva"
private fun setText(s: LoggedSet, timed: Boolean) =
    (s.weightKg?.let { "${kg(it).removeSuffix(" kg")} × " } ?: "") + if (timed) secondsText(s.reps) else "${s.reps}"

/** Las veces que se ha pintado la sesión entera: la cuenta atrás del descanso no debe hacerlo cada segundo (EntrenarTest). */
internal var strengthPaints = 0

/**
 * Al girar el móvil, cambiar de modo o que el sistema cierre la app, la sesión sigue en la misma serie y con el mismo
 * descanso: el descanso lo guarda el núcleo (Rest.kt, UX T4) y «Deshacer» lo devuelve con la serie.
 */
@Composable
fun StrengthSession(app: BrivelApp, date: String, version: Int, act: Act, close: () -> Unit) {
    val screen = remember(version) { app.strengthScreen(date) } ?: return close()
    val exercises = screen.exercises
    val rest = remember(version) { app.rest(date) }
    SideEffect { strengthPaints++ }
    BackHandler(onBack = close)
    // La pantalla no se apaga entre series
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    fun firstPending() = exercises.indexOfFirst { it.done.size < it.sets }
    val resume = remember { app.resumeSet(date) }  // al abrir, la serie que toca tras la última apuntada (R4 P-05)
    var mode by rememberSaveable { mutableStateOf("set") }
    var current by rememberSaveable { mutableIntStateOf(resume?.exercise ?: firstPending().coerceAtLeast(0)) }
    var setNo by rememberSaveable { mutableIntStateOf(resume?.set ?: ((exercises.getOrNull(current)?.done?.size ?: 0) + 1)) }
    var logged by rememberSaveable(stateSaver = jsonSaver<Pair<StrengthExercise, LoggedSet>?>()) {
        // La última serie apuntada: al girar o al volver con el descanso en marcha, su valoración sigue (UX-R10a-003)
        mutableStateOf(rest?.let { r -> exercises.firstOrNull { it.name == r.exercise }?.let { ex -> ex.done.firstOrNull { it.set == r.set }?.let { ex to it } } })
    }
    // Tras "Serie hecha", el descanso a pantalla; al abrir una serie de la tabla, la serie y el descanso abajo
    var restView by rememberSaveable { mutableStateOf(rest != null && rest.endsAt > app.nowMillis()) }  // la serie recién apuntada, en el descanso
    var picking by rememberSaveable { mutableStateOf(false) }  // entreno libre: eligiendo un ejercicio que añadir
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }  // ejercicio con series que se va a quitar
    var adding by rememberSaveable { mutableStateOf(false) }  // «Otra serie»: una de más en un ejercicio ya acabado

    /** La serie que toca según el núcleo (alterna las superseries); sin ninguna, la sesión completa. */
    fun goNext(from: Int): Boolean {
        val next = app.nextSet(date, from)
        if (next != null) { current = next.exercise; setNo = next.set }
        else {
            val fresh = app.strengthScreen(date)?.exercises ?: emptyList()
            current = from.coerceIn(0, (fresh.size - 1).coerceAtLeast(0))
            setNo = (fresh.getOrNull(from)?.sets ?: 0) + 1
        }
        return next != null
    }
    // Entreno libre: cada cambio vuelve a buscar la serie que toca (puede haber una nueva, o haberse ido la actual)
    fun edit(success: String? = null, block: () -> Unit) { act.run(success, block = block); goNext(current) }
    /** Una serie de más en el ejercicio `i` (en el libre, también en su lista de series); se apunta en la vista Serie. */
    fun more(i: Int) {
        val ex = exercises[i]
        if (screen.free) act.run { app.changeWorkoutSets(ex.name, 1) }
        current = i; setNo = ex.done.size + 1; adding = true; mode = "set"; restView = false
    }
    /** «Borrar la serie»: el camino fijo, sin límite de tiempo, de «Deshacer» (decisión 1 del director); sigue por la que toca. */
    fun removeSet(ex: StrengthExercise, set: Int) = act.run {
        app.deleteSet(date, ex.name, set)
        logged = null
        restView = false
        goNext(exercises.indexOfFirst { it.name == ex.name }.coerceAtLeast(0))
    }
    // «Deshacer» de «Serie hecha» (o una sincronización) quitó la serie apuntada: se vuelve a ella, sin descanso (R4 P-02)
    LaunchedEffect(screen) {
        val (ex, s) = logged ?: return@LaunchedEffect
        val i = exercises.indexOfFirst { it.name == ex.name }
        if (exercises.getOrNull(i)?.done?.any { it.set == s.set } == true) return@LaunchedEffect
        if (i >= 0) { current = i; setNo = s.set }
        logged = null
        restView = false
    }
    // En marcha o acabado: cambia una vez, al final. La cuenta atrás la pintan RestView y RestBar, sin repintar la sesión
    val haptic = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val running by produceState(rest != null && rest.endsAt > app.nowMillis(), rest) {
        val left = (rest?.endsAt ?: 0L) - app.nowMillis()
        value = left > 0
        if (left <= 0) return@produceState
        delay(left)
        value = false
        // Con la sesión delante: vibra y lo dice el aviso, también a TalkBack (R4 P-04 B, R9). Fuera, la notificación
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            act.show(REST_DONE)
        }
    }
    // Fuera de la app, la cuenta atrás en una notificación y el aviso al acabar (RestAlert.kt); al volver, se quitan
    val context = LocalContext.current
    val next = exercises.getOrNull(current)?.let { "Después: ${it.name} · serie $setNo" }.orEmpty()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // Al girar también se para la actividad: ahí no sale de la app y no hay nada que avisar
        if ((context as? android.app.Activity)?.isChangingConfigurations != true) scheduleRest(context, app.rest(date), next, app.nowMillis())
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { scheduleRest(context, null, next) }
    DisposableEffect(Unit) { onDispose { scheduleRest(context, null, "") } }
    var notifyOk by remember { mutableStateOf(canNotify(context)) }  // no se guarda: se lee del sistema
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifyOk = it }
    val exactOk = remember(version) { exactAlarms(context) }  // al volver de Ajustes, version cambia y se lee otra vez
    // shortcut: se ofrece una vez por sesión abierta; si se niega, vuelve a salir en la siguiente
    var askedExact by rememberSaveable { mutableStateOf(false) }

    // Tras «Serie hecha», el descanso desde arriba: con letra grande, la serie se había desplazado y el anillo quedaba fuera
    val scroll = rememberScrollState()
    LaunchedEffect(restView) { if (restView) scroll.scrollTo(0) }

    Column(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "Cerrar la sesión" }) {
                    Glyph(R.drawable.ic_chevron_left, 24.dp)
                }
                Text(screen.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text("${exercises.sumOf { it.done.size }}/${exercises.sumOf { it.sets }} series", fontFamily = Mono, fontSize = 13.sp, color = Palette.muted)
            }
            Segmented(listOf("set" to "Serie", "session" to "Sesión"), mode) { mode = it }
        }
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val e = exercises.getOrNull(current)
            when {
                screen.free && exercises.isEmpty() -> Module { Secondary("Tu entreno está vacío. Añade el primer ejercicio y apunta cada serie.") }
                mode == "session" -> {
                    screen.notes?.let { Secondary(it) }  // calentamiento y esfuerzo, como en la tarjeta de Hoy
                    exercises.forEachIndexed { i, ex ->
                        SessionRows(ex, i == current, setNo, extra = {
                            if (!screen.free) TextButton(onClick = { more(i) }) { LinkText("Otra serie") }
                            if (screen.free) {
                                ChipRow {
                                    TextButton(onClick = { more(i) }) { LinkText("Otra serie") }
                                    if (ex.sets > maxOf(1, ex.done.size)) TextButton(onClick = { edit { app.changeWorkoutSets(ex.name, -1) } }) { LinkText("Una serie menos") }
                                    TextButton(onClick = {
                                        if (ex.done.isEmpty()) edit { app.removeWorkoutExercise(ex.name) } else removing = ex.name  // sin series se deshace
                                    }, modifier = Modifier.semantics { contentDescription = "Quitar ${ex.name}" }) { LinkText("Quitar") }
                                }
                                if (i > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("En superserie con el anterior", fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Switch(ex.superset != null && exercises[i - 1].superset == ex.superset, { on -> edit { app.linkWorkoutExercise(ex.name, on) } })
                                }
                            }
                        }) { set ->
                            current = i; setNo = set; mode = "set"; restView = false
                        }
                    }
                }
                rest != null && running && restView -> {
                    if (!notifyOk && Build.VERSION.SDK_INT >= 33) TextButton(onClick = { askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        LinkText("Avisarme al acabar el descanso si salgo de la app")
                    } else if (notifyOk && !exactOk && !askedExact) TextButton(onClick = { askedExact = true; askExactAlarms(context) }) {
                        LinkText("Avisarme justo al acabar")  // sin alarma exacta, el aviso puede llegar algo tarde
                    }
                    RestView(app, rest, e, setNo, logged,
                        adjust = { s -> act.run { app.adjustRest(s) } },  // otra acción: quita el «Deshacer» de la serie
                        skip = { act.run { app.skipRest() } },
                        remove = ::removeSet,
                        rate = { rir ->
                            logged?.let { (ex, s) ->
                                act.run { app.logSet(date, ex.name, s.set, s.weightKg, s.reps, rir, s.kind) }
                                logged = ex to s.copy(rir = rir)
                            }
                        })
                }
                e == null || !adding && setNo > e.sets && firstPending() < 0 -> Finished(screen.other, close)
                else -> SetView(app, e, setNo, exercises.getOrNull(current + 1),
                    swap = { r: String -> act.run { app.swapExercise(date, e.name, r) } }
                        .takeIf { !screen.free && app.canSwapExercises(date) && e.done.isEmpty() },
                    restOver = rest?.endsAt?.takeIf { !running }, remove = { removeSet(e, setNo) }) { weight, reps, kind ->
                    val editing = e.done.firstOrNull { it.set == setNo }
                    act.run {
                        // Una serie nueva la apunta setDone, que empieza el descanso si toca (en una superserie, al acabar la
                        // ronda) y se deshace; corregir una ya apuntada no toca el descanso. Con un error, la misma serie
                        if (editing != null) app.logSet(date, e.name, setNo, weight, reps, editing.rir, kind)
                        else app.setDone(date, e.name, setNo, weight, reps, kind)
                        logged = e to LoggedSet(setNo, weight, reps, editing?.rir, kind)
                        adding = false
                        goNext(current)
                        if (editing == null) restView = app.rest(date) != null
                    }
                }
            }
            // Tras acabar un ejercicio, la serie de más: ya ha pasado al siguiente o a «Sesión completa»
            val again = logged?.first?.name?.let { n -> exercises.indexOfFirst { it.name == n } }
                ?.takeIf { it >= 0 && mode == "set" && !adding && exercises[it].done.size >= exercises[it].sets }
            if (again != null) TextButton(onClick = { more(again) }) { LinkText("Otra serie de ${exercises[again].name}") }
            if (screen.free) ChipRow {
                SecondaryButton("Añadir ejercicio") { picking = true }
                if (mode == "session") TextButton(onClick = { confirmDiscard = true }) { LinkText("Descartar el entreno") }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (rest != null && running && (mode == "session" || !restView)) RestBar(app, rest)
    }
    if (picking) ExercisePicker(app, { picking = false }) { name ->
        picking = false
        restView = false
        edit { app.addWorkoutExercise(name) }
    }
    removing?.let { name ->
        AlertDialog(onDismissRequest = { removing = null }, containerColor = Palette.surface,
            title = { Text("¿Quitar $name y sus series de hoy?") },
            confirmButton = { TextButton(onClick = { removing = null; edit("Ejercicio quitado") { app.removeWorkoutExercise(name) } }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar") } })
    }
    if (confirmDiscard) DiscardWorkoutDialog({ confirmDiscard = false }) {
        confirmDiscard = false
        act.run("Entreno descartado: hoy vuelve a tu plan") { app.discardWorkout() }
        close()
    }
}

@Composable
private fun SetView(app: BrivelApp, e: StrengthExercise, setNo: Int, next: StrengthExercise?, swap: ((String) -> Unit)?,
                    restOver: Long?, remove: () -> Unit, done: (Double?, Int, String?) -> Unit) {
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }  // "card" o "swap"
    val today = e.done.firstOrNull { it.set == setNo }
    val previous = today ?: e.previous.firstOrNull { it.set == setNo }
    // El peso de partida: al corregir, el de esa serie; si no, el de la última serie de trabajo de hoy, el propuesto o
    // el de la última vez
    val lastToday = e.done.lastOrNull { it.kind != "warmup" && it.kind != "drop" }
    // Lo ajustado con − y + sobrevive a girar (UX-R10a-003)
    var weight by rememberSaveable(e.name, setNo) { mutableStateOf(if (today != null) today.weightKg else lastToday?.weightKg ?: e.weightKg ?: previous?.weightKg) }
    var kind by rememberSaveable(e.name, setNo) { mutableStateOf(today?.kind) }
    // Con el mismo peso, las repeticiones de la última vez; si cambia el peso, el mínimo del rango (progresión doble)
    var reps by rememberSaveable(e.name, setNo) { mutableIntStateOf(e.done.firstOrNull { it.set == setNo }?.reps
        ?: previous?.takeIf { it.weightKg == e.weightKg }?.reps ?: e.repsLow) }
    var typing by rememberSaveable { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (n in 1..maxOf(e.sets, e.done.size)) {
            Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                .background(if (e.done.any { it.set == n }) Palette.ok else Palette.chip))
        }
    }
    if (today == null && restOver != null) RestOver(app, restOver)  // al volver con el descanso ya pasado (R4 P-04)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Palette.band), contentAlignment = Alignment.Center) {
            ExerciseFigure(app, e.name, 56.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(e.name, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 26.sp)
            Secondary("Serie $setNo de ${maxOf(e.sets, setNo)} · ${e.repsLow}–${e.repsHigh} ${if (e.timed) "segundos" else "repeticiones"}")
            e.rir?.let { Text(effort(it), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            e.original?.let { Secondary("En lugar de $it") }
            e.superset?.let { Secondary("Superserie $it: alterna sus ejercicios y descansa al acabar la ronda") }
        }
    }
    ChipRow {
        // Si ya lo has hecho, la ficha abre con tu historial delante y el enlace lo dice (R3b C6)
        TextButton(onClick = { sheet = "card" }) { LinkText(if (e.previous.isNotEmpty() || e.done.isNotEmpty()) "Cómo se hace · Tu historial" else "Cómo se hace") }
        if (swap != null) TextButton(onClick = { sheet = "swap" }) { LinkText("Cambiar ejercicio") }
    }
    sheet?.let { s ->
        ExerciseSheet(app, e.name, e.original, { sheet = null }, swap?.takeIf { s == "swap" }?.let { f -> { r: String -> sheet = null; f(r) } })
    }
    e.suggestion?.let {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.okSoft).padding(12.dp)) {
            Text(it, fontSize = 14.sp)
        }
    }
    val width = rememberTextWidth()
    val labelStyle = LocalTextStyle.current.copy(fontSize = 14.sp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val repsLabel = if (e.timed) "segundos" else "repeticiones"
        // Con letra grande, «repeti-ciones» se partía y las dos tarjetas quedaban de alto distinto
        val stacked = width(repsLabel, labelStyle) + 20.dp > (maxWidth - 12.dp) / 2
        @Composable fun weightStepper(m: Modifier) = Stepper("kg", weightText(weight), m, onTap = { typing = true },
            minus = { weight = weight?.let { w -> (w - 2.5).takeIf { it > 0 } } },
            plus = { weight = (weight ?: 0.0) + 2.5 })
        @Composable fun repsStepper(m: Modifier) = Stepper(repsLabel, amount(e, reps), m,
            minus = { reps = (reps - if (e.timed) 5 else 1).coerceAtLeast(1) },
            plus = { reps = (reps + if (e.timed) 5 else 1).coerceAtMost(600) })
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            weightStepper(Modifier.fillMaxWidth())
            repsStepper(Modifier.fillMaxWidth())
        } else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            weightStepper(Modifier.weight(1f).fillMaxHeight())
            repsStepper(Modifier.weight(1f).fillMaxHeight())
        }
    }
    if (e.barbell) weight?.let { w -> app.plates(w)?.let { Secondary(it) } }
    // Tipo de serie: las de calentamiento y las descendentes se suman a las del plan y no cuentan para subir el peso
    ChipRow {
        Chip(selected = kind == null, label = { Text("Normal") }, onClick = { kind = null })
        SET_KINDS.forEach { (k, label) -> Chip(selected = kind == k, label = { Text(label) }, onClick = { kind = k }) }
    }
    PrimaryButton(if (today != null) "Guardar cambio" else "Serie hecha", Modifier.fillMaxWidth()) { done(weight, reps, kind) }
    if (today != null) TextButton(onClick = remove) { LinkText("Borrar la serie") }  // el camino fijo de «Deshacer» (R4 P-02)
    previous?.takeIf { e.done.none { it.set == setNo } }?.let { Secondary("La última vez: ${setText(it, e.timed)}") }
    next?.let {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = Palette.muted)) { append("Después: ") }
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.name) }
        }, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 20.sp)
    }
    if (typing) WeightDialog(weight, { typing = false }) { weight = it; typing = false }
}

@Composable
private fun Stepper(label: String, value: String, modifier: Modifier, onTap: (() -> Unit)? = null, minus: () -> Unit, plus: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Palette.surface).padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Secondary(label)
        // Misma altura con "Sin peso" que con un número, para que las dos tarjetas queden parejas
        Box(Modifier.heightIn(min = 48.dp).then(if (onTap != null) Modifier.clickable(onClickLabel = "Escribir el peso", onClick = onTap) else Modifier),
            contentAlignment = Alignment.Center) {
            Text(value, fontFamily = Mono, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = if (value.length > 5) 26.sp else 38.sp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−", "Menos $label", minus)
            StepButton("+", "Más $label", plus)
        }
    }
}

@Composable
private fun StepButton(text: String, description: String, onClick: () -> Unit) {
    Box(Modifier.width(56.dp).heightIn(min = 48.dp).clip(CircleShape).background(Palette.chip)
        .clickable(onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun WeightDialog(weight: Double?, dismiss: () -> Unit, save: (Double?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(weight?.let { kg(it).removeSuffix(" kg") } ?: "") }
    AlertDialog(onDismissRequest = dismiss, containerColor = Palette.surface,
        title = { Text("Peso") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("kg") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Secondary("Vacío: con tu peso corporal.")
            }
        },
        confirmButton = { TextButton(onClick = { save(text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.5..500.0 }) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } })
}

@Composable
private fun RestView(app: BrivelApp, rest: RestState, e: StrengthExercise?, setNo: Int, logged: Pair<StrengthExercise, LoggedSet>?,
                     adjust: (Int) -> Unit, skip: () -> Unit, remove: (StrengthExercise, Int) -> Unit, rate: (Int) -> Unit) {
    val left = rememberLeft(app, rest.endsAt)
    val total = rest.seconds
    val ok = Palette.ok
    val track = Palette.chip
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(220.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 14.dp.toPx()
                drawArc(track, 0f, 360f, false, style = Stroke(w))
                drawArc(ok, -90f, 360f * left / total.coerceAtLeast(1), false, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%d:%02d".format(left / 60, left % 60), fontFamily = Mono, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 44.sp))
                Text("descanso de %d:%02d".format(total / 60, total % 60), color = Palette.muted, maxLines = 1, softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp), modifier = Modifier.padding(horizontal = 24.dp))
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton("−15 s") { adjust(-15) }
        SecondaryButton("+15 s") { adjust(15) }
        SecondaryButton("Saltar", onClick = skip)
    }
    logged?.let { (ex, s) ->
        Module(background = Palette.okSoft) {
            Secondary("${ex.name} · serie ${s.set} apuntada")
            Text(setText(s, ex.timed), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { remove(ex, s.set) }) { LinkText("Borrar la serie") }  // el camino fijo de «Deshacer» (R4 P-02)
            // Opcional: con lo que te quedaba, Brivel no sube el peso si fuiste más cerca del fallo de lo indicado
            ex.rir?.let {
                Secondary("¿Cuántas más podías hacer?")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 0..4) {
                        val on = s.rir == n
                        Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape)
                            .background(if (on) Palette.ok else Palette.surface)
                            .clickable(onClickLabel = "Me quedaban ${if (n == 4) "4 o más" else n}") { rate(n) },
                            contentAlignment = Alignment.Center) {
                            Text(if (n == 4) "4+" else "$n", fontFamily = Mono, fontWeight = FontWeight.SemiBold,
                                color = if (on) Palette.onOk else Palette.text)
                        }
                    }
                }
            }
        }
    }
    e?.let {
        Module {
            Secondary("Ahora")
            Text("${it.name} · serie $setNo", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            (it.done.firstOrNull { d -> d.set == setNo } ?: it.previous.firstOrNull { p -> p.set == setNo })
                ?.let { s -> Secondary("La última vez: ${setText(s, it.timed)}") }
        }
    }
}

@Composable
private fun RestBar(app: BrivelApp, rest: RestState) {
    val left = rememberLeft(app, rest.endsAt)
    val total = rest.seconds
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).clip(CircleShape).background(Palette.text)
        .padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Descanso", color = Palette.bg, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(Palette.muted)) {
            Box(Modifier.fillMaxWidth(left / total.coerceAtLeast(1).toFloat()).height(6.dp).background(Palette.ok))
        }
        Text("%d:%02d".format(left / 60, left % 60), color = Palette.bg, fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    }
}

/**
 * Los segundos que quedan hasta `end`: repinta solo a quien lo lee y solo cuando cambia la cifra, no la sesión entera
 * (como useLeft de la web, UX-R10W-002). No es región viva: TalkBack no lo lee cada segundo (R9).
 */
@Composable
private fun rememberLeft(app: BrivelApp, end: Long): Int {
    fun left() = ((end - app.nowMillis() + 999) / 1000).toInt().coerceAtLeast(0)
    val left by produceState(left(), end) {
        while (true) {
            value = left()
            if (value == 0) break
            delay(250)
        }
    }
    return left
}

/** «Descanso terminado hace 1:40», cada segundo, hasta que el núcleo deja de decirlo (15 min). */
@Composable
private fun RestOver(app: BrivelApp, end: Long) {
    val text by produceState(restOverText(((app.nowMillis() - end) / 1000).toInt()), end) {
        while (value != null) {
            delay(1000)
            value = restOverText(((app.nowMillis() - end) / 1000).toInt())
        }
    }
    text?.let { Secondary(it) }
}

/** Un ejercicio en la vista Sesión: una fila por serie con la última vez, lo de hoy y la serie actual marcada. */
@Composable
private fun SessionRows(e: StrengthExercise, isCurrent: Boolean, currentSet: Int, extra: @Composable () -> Unit = {}, open: (Int) -> Unit) {
    Module {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${e.done.size}/${e.sets}", fontFamily = Mono, fontSize = 13.sp, color = Palette.muted)
        }
        e.superset?.let { Source("Superserie $it") }
        Row(Modifier.fillMaxWidth()) {
            listOf("SERIE" to 0.7f, "ANTERIOR" to 1.4f, if (e.timed) "PESO" to 1f else "kg" to 1f, (if (e.timed) "s" else "REPS") to 1f).forEachIndexed { i, (h, w) ->
                Text(h, Modifier.weight(w), fontWeight = FontWeight.SemiBold, color = Palette.muted, maxLines = 1, softWrap = false,
                    textAlign = if (i >= 2) TextAlign.Center else TextAlign.Start,
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp))
            }
            Spacer(Modifier.width(36.dp))
        }
        for (n in 1..maxOf(e.sets, e.done.size)) {
            val today = e.done.firstOrNull { it.set == n }
            val before = e.previous.firstOrNull { it.set == n }
            val now = isCurrent && n == currentSet && today == null
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Abrir la serie $n") { open(n) }
                .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // La letra del tipo de serie (C, D o F) junto al número; TalkBack lee el nombre entero
                Text("$n" + (today?.kind?.let { " " + SET_KINDS.getValue(it).first() } ?: ""), Modifier.weight(0.7f)
                    .semantics { contentDescription = "Serie $n" + (today?.kind?.let { ", " + SET_KINDS.getValue(it).lowercase() } ?: "") }, fontFamily = Mono)
                Text(before?.let { setText(it, e.timed) } ?: "—", Modifier.weight(1.4f), fontFamily = Mono, fontSize = 13.sp, color = Palette.muted,
                    style = LocalTextStyle.current.copy(hyphens = Hyphens.None))
                Cell(today?.let { weightText(it.weightKg) } ?: "—", today != null, now, Modifier.weight(1f))
                Cell(today?.let { amount(e, it.reps) } ?: "—", today != null, now, Modifier.weight(1f))
                Box(Modifier.padding(start = 6.dp).size(30.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (today != null) Palette.ok else Palette.chip), contentAlignment = Alignment.Center) {
                    Glyph(R.drawable.ic_check, 16.dp, if (today != null) Palette.onOk else Palette.muted)
                }
            }
        }
        extra()
    }
}

@Composable
private fun Cell(text: String, done: Boolean, now: Boolean, modifier: Modifier) {
    Box(modifier.padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp))
        .background(if (done) Palette.okSoft else if (now) Palette.surface else Palette.chip)
        .then(if (now) Modifier.border(2.dp, Palette.ok, RoundedCornerShape(10.dp)) else Modifier)
        .padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, fontFamily = Mono, color = if (done) Palette.text else Palette.muted, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = if (text.length > 5) 11.sp else 13.sp))
    }
}

@Composable
private fun Finished(other: List<String>, close: () -> Unit) {
    Module(background = Palette.okSoft) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph(R.drawable.ic_check, 22.dp, Palette.ok)
            SectionTitle("Sesión completa")
        }
        Secondary("Queda apuntada: la próxima vez Brivel te propone el peso con estas series.")
        other.forEach { Secondary(it) }
        PrimaryButton("Terminar", Modifier.fillMaxWidth(), onClick = close)
    }
}
