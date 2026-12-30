package app.brivel.android

import androidx.annotation.DrawableRes
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.BrivelApp
import app.brivel.app.FIGURES
import app.brivel.app.LoggedSet
import app.brivel.app.REST_DONE
import app.brivel.app.restNextText
import app.brivel.app.RestState
import app.brivel.app.restOverText
import app.brivel.app.SET_KINDS
import app.brivel.app.StrengthExercise
import app.brivel.app.kg
import app.brivel.app.secondsText
import app.brivel.app.polylines
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// Sesión de fuerza a pantalla completa: Serie (una cada vez, números grandes) y Sesión (toda la sesión en tabla).
// Para leerla a un metro (decisión 1 de Gabriel del 2026-12-09, opción B; R4 P-03 B dentro de la barra de acción de
// R3b C2, con las medidas de la decisión 2 del director; d1-especificacion.md): una cifra por fila, de Num.far sin
// encoger, − y + de Target.large que repiten al mantenerlos, y «Serie hecha» fija abajo. Revisa la regla del 2026-11-18
// («las cifras grandes encogen hasta caber»), que sigue para las casillas de la tabla de «Sesión».

/** Mantener − o + : el primer paso al bajar el dedo, el siguiente a los 400 ms y después uno cada 100 ms (R4 P-03). */
private const val REPEAT_WAIT_MS = 400L
private const val REPEAT_MS = 100L
/** La cifra más ancha que tiene que caber entre − y +: 5 caracteres. La regla no mira el valor escrito, a propósito. */
private const val WIDEST = "102,5"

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
    // El tiempo del entreno (StrengthFlow.kt): corre con la sesión a la vista y se para al salir, también con «atrás»
    var ending by rememberSaveable { mutableStateOf(false) }  // «¿Terminas aquí?»
    val training by produceState(app.trainingText(date), version) {
        app.beginTraining(date)
        while (true) { value = app.trainingText(date); delay(10_000) }
    }
    // Cerrar antes de guardar: así el aviso con «Deshacer» es el último y se queda a la vista
    val finish = { close(); act.run { app.finishTraining(date) } }
    /** «Terminar»: sin series, sale; con todas, las guarda; a medias, pregunta. */
    val end = {
        if (training == null || exercises.all { it.done.isEmpty() }) close()
        else if (app.strengthHalf(date) != null) act.run { ending = true }  // otra acción: quita el aviso de la serie, que taparía la hoja
        else finish()
    }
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
    val done = restNextText(exercises.getOrNull(current)?.name, setNo)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // Al girar también se para la actividad: ahí no sale de la app y no hay nada que avisar
        if ((context as? android.app.Activity)?.isChangingConfigurations != true) scheduleRest(context, app.rest(date), next, app.nowMillis(), done)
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

    // Qué vista toca: la barra de acción va fuera del desplazamiento y hay que saberlo antes de pintar el contenido
    val e = exercises.getOrNull(current)
    val empty = screen.free && exercises.isEmpty()
    val inRest = !empty && mode == "set" && rest != null && running && restView
    val inSet = !empty && mode == "set" && !inRest && e != null && !(!adding && setNo > e.sets && firstPending() < 0)
    // El borrador de la serie, fuera de SetView: «Serie hecha» vive en la barra de acción, que no se desplaza. Lo escrito
    // y lo ajustado con − y + sobreviven a girar (UX-R10a-003)
    val today = e?.done?.firstOrNull { it.set == setNo }
    val previous = today ?: e?.previous?.firstOrNull { it.set == setNo }
    val draft = SetDraft(
        rememberSaveable(e?.name, setNo) { mutableStateOf(startWeight(e, today, previous)) },
        rememberSaveable(e?.name, setNo) { mutableIntStateOf(startReps(e, today, previous)) },
        rememberSaveable(e?.name, setNo) { mutableStateOf(today?.kind) },
    )
    /** «Serie hecha» o «Guardar cambio»: apunta lo del borrador. */
    fun save(ex: StrengthExercise) {
        val weight = draft.weight.value.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }  // vacío: con tu peso corporal
        val reps = draft.reps.value
        val kind = draft.kind.value
        val editing = ex.done.firstOrNull { it.set == setNo }
        act.run {
            // Una serie nueva la apunta setDone, que empieza el descanso si toca (en una superserie, al acabar la
            // ronda) y se deshace; corregir una ya apuntada no toca el descanso. Con un error, la misma serie
            if (editing != null) app.logSet(date, ex.name, setNo, weight, reps, editing.rir, kind)
            else app.setDone(date, ex.name, setNo, weight, reps, kind)
            logged = ex to LoggedSet(setNo, weight, reps, editing?.rir, kind)
            adding = false
            goNext(current)
            if (editing == null) restView = app.rest(date) != null
        }
    }
    val adjust = { s: Int -> act.run { app.adjustRest(s) } }  // otra acción: quita el «Deshacer» de la serie
    val skip = { act.run { app.skipRest() } }

    Column(Modifier.fillMaxSize().background(Palette.bg).imePadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = Space.screenX)
                .padding(top = Space.group, bottom = Space.screenY),
            verticalArrangement = Arrangement.spacedBy(Space.cards),
        ) {
            // La cabecera se desplaza con el contenido: fija, con letra de accesibilidad se comía la pantalla
            // (UX-R10i-002). «Terminar» (o «Cerrar», si ya estaba hecha) lleva su nombre a la vista (decisión 2 del director); si no cabe todo, «N/M
            // series» baja de fila
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.row), verticalArrangement = Arrangement.spacedBy(Space.text),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(screen.title, fontSize = Type.headline, fontWeight = FontWeight.ExtraBold)
                    training?.let { Text(it, fontSize = Type.caption, fontWeight = FontWeight.SemiBold, color = Palette.ok) }
                }
                Text("${exercises.sumOf { it.done.size }}/${exercises.sumOf { it.sets }} series", fontFamily = Mono,
                    fontSize = Type.caption, color = Palette.muted)
                SecondaryButton(if (training != null) "Terminar" else "Cerrar", onClick = end)
            }
            Segmented(listOf("set" to "Serie", "session" to "Sesión"), mode) { mode = it }
            when {
                empty -> Module { Secondary("Tu entreno está vacío. Añade el primer ejercicio y apunta cada serie.") }
                mode == "session" -> {
                    screen.notes?.let { Secondary(it) }  // calentamiento y esfuerzo, como en la tarjeta de Hoy
                    exercises.forEachIndexed { i, ex ->
                        SessionRows(ex, i == current, setNo, extra = {
                            if (!screen.free) ActionButton(onClick = { more(i) }) { ActionText("Otra serie") }
                            if (screen.free) {
                                ChipRow {
                                    ActionButton(onClick = { more(i) }) { ActionText("Otra serie") }
                                    if (ex.sets > maxOf(1, ex.done.size)) ActionButton(onClick = { edit { app.changeWorkoutSets(ex.name, -1) } }) { ActionText("Una serie menos") }
                                    ActionButton(onClick = {
                                        if (ex.done.isEmpty()) edit { app.removeWorkoutExercise(ex.name) } else removing = ex.name  // sin series se deshace
                                    }, modifier = Modifier.semantics { contentDescription = "Quitar ${ex.name}" }) { ActionText("Quitar") }
                                }
                                if (i > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                                    Text("En superserie con el anterior", fontSize = Type.secondary, modifier = Modifier.weight(1f))
                                    Switch(ex.superset != null && exercises[i - 1].superset == ex.superset, { on -> edit { app.linkWorkoutExercise(ex.name, on) } })
                                }
                            }
                        }) { set ->
                            current = i; setNo = set; mode = "set"; restView = false
                        }
                    }
                }
                inRest && rest != null -> {
                    if (!notifyOk && Build.VERSION.SDK_INT >= 33) ActionButton(onClick = { askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        ActionText("Avisarme al acabar el descanso si salgo de la app")
                    } else if (notifyOk && !exactOk && !askedExact) {
                        // El porqué, delante del permiso (T6 §P12): lo pide una pantalla del sistema
                        Secondary("Sin este permiso, el aviso de fin de descanso puede llegar algo tarde si sales de la app.")
                        ActionButton(onClick = { askedExact = true; askExactAlarms(context) }) { ActionText("Avisarme justo al acabar") }
                    }
                    RestView(app, rest, e, setNo, logged,
                        remove = ::removeSet,
                        rate = { rir ->
                            logged?.let { (ex, s) ->
                                act.run { app.logSet(date, ex.name, s.set, s.weightKg, s.reps, rir, s.kind) }
                                logged = ex to s.copy(rir = rir)
                            }
                        })
                }
                inSet && e != null -> SetView(app, e, setNo, exercises.getOrNull(current + 1),
                    swap = { r: String -> act.run { app.swapExercise(date, e.name, r) } }
                        .takeIf { !screen.free && app.canSwapExercises(date) && e.done.isEmpty() },
                    restOver = rest?.endsAt?.takeIf { !running }, remove = { removeSet(e, setNo) }, draft = draft)
                else -> Finished(screen.other, end)
            }
            // Tras acabar un ejercicio, la serie de más: ya ha pasado al siguiente o a «Sesión completa»
            val again = logged?.first?.name?.let { n -> exercises.indexOfFirst { it.name == n } }
                ?.takeIf { it >= 0 && mode == "set" && !adding && exercises[it].done.size >= exercises[it].sets }
            if (again != null) ActionButton(onClick = { more(again) }) { ActionText("Otra serie de ${exercises[again].name}") }
            if (screen.free) ChipRow {
                SecondaryButton("Añadir ejercicio") { picking = true }
                if (mode == "session") ActionButton(onClick = { confirmDiscard = true }) { ActionText("Descartar el entreno") }
            }
        }
        // La barra de acción: fija abajo, en la zona del pulgar y fuera del desplazamiento (R3b C2). «Sesión», «Sesión
        // completa» y el entreno vacío no tienen una acción principal: ahí el descanso sigue pegado abajo, como hasta ahora
        when {
            inRest -> ActionBar(act.notices) { RestActions(adjust, skip) }
            inSet && e != null -> ActionBar(act.notices) {
                if (rest != null && running) RestBar(app, rest)  // el descanso en marcha, encima de la acción
                PrimaryButton(if (today != null) "Guardar cambio" else "Serie hecha",
                    Modifier.fillMaxWidth().heightIn(min = Target.large)) { save(e) }
            }
            rest != null && running -> RestBar(app, rest)
        }
    }
    if (ending) app.strengthHalf(date)?.let { EndSheet(it.endText, finish, later = close) { ending = false } }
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

/** El borrador de la serie (el peso escrito, las repeticiones y el tipo), que vive fuera de SetView: ver StrengthSession. */
private data class SetDraft(val weight: MutableState<String>, val reps: MutableIntState, val kind: MutableState<String?>)

/**
 * El peso de partida: al corregir, el de esa serie; si no, el de la última serie de trabajo de hoy, el propuesto o el de
 * la última vez. Como texto, que es lo que se escribe en la tarjeta («» : sin peso, con tu peso corporal).
 */
private fun startWeight(e: StrengthExercise?, today: LoggedSet?, previous: LoggedSet?): String {
    val lastToday = e?.done?.lastOrNull { it.kind != "warmup" && it.kind != "drop" }
    val w = if (today != null) today.weightKg else lastToday?.weightKg ?: e?.weightKg ?: previous?.weightKg
    return w?.let { kg(it).removeSuffix(" kg") } ?: ""
}

/** Con el mismo peso, las repeticiones de la última vez; si cambia el peso, el mínimo del rango (progresión doble). */
private fun startReps(e: StrengthExercise?, today: LoggedSet?, previous: LoggedSet?): Int =
    today?.reps ?: previous?.takeIf { it.weightKg == e?.weightKg }?.reps ?: e?.repsLow ?: 1

@Composable
private fun SetView(app: BrivelApp, e: StrengthExercise, setNo: Int, next: StrengthExercise?, swap: ((String) -> Unit)?,
                    restOver: Long?, remove: () -> Unit, draft: SetDraft) {
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }  // "card" o "swap"
    val today = e.done.firstOrNull { it.set == setNo }
    val previous = today ?: e.previous.firstOrNull { it.set == setNo }

    Row(horizontalArrangement = Arrangement.spacedBy(Space.text)) {
        for (n in 1..maxOf(e.sets, e.done.size)) {
            Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(Radius.mark))
                .background(if (e.done.any { it.set == n }) Palette.ok else Palette.chip))
        }
    }
    if (today == null && restOver != null) RestOver(app, restOver)  // al volver con el descanso ya pasado (R4 P-04)
    val figure = @Composable {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radius.inset)).background(Palette.band), contentAlignment = Alignment.Center) {
            ExerciseFigure(app, e.name, 56.dp)
        }
    }
    val about = @Composable {
        Text(e.name, fontSize = Type.cardTitle, fontWeight = FontWeight.ExtraBold, lineHeight = 26.sp)
        Secondary("Serie $setNo de ${maxOf(e.sets, setNo)} · ${e.repsLow}–${e.repsHigh} ${if (e.timed) "segundos" else "repeticiones"}")
        e.rir?.let { Text(effort(it), fontSize = Type.secondary, fontWeight = FontWeight.Bold) }
        e.original?.let { Secondary("En lugar de $it") }
        e.superset?.let { Secondary("Superserie $it: alterna sus ejercicios y descansa al acabar la ronda") }
    }
    // Con letra muy grande, el nombre baja debajo del dibujo: al lado no le quedaba ancho y se partía (como SessionCard)
    if (LocalDensity.current.fontScale >= 1.5f) Column(verticalArrangement = Arrangement.spacedBy(Space.row)) {
        figure()
        about()
    } else Row(horizontalArrangement = Arrangement.spacedBy(Space.group)) {
        figure()
        Column(Modifier.weight(1f)) { about() }
    }
    ChipRow {
        // Si ya lo has hecho, la ficha abre con tu historial delante y el enlace lo dice (R3b C6)
        ActionButton(onClick = { sheet = "card" }) { ActionText(if (e.previous.isNotEmpty() || e.done.isNotEmpty()) "Cómo se hace · Tu historial" else "Cómo se hace") }
        if (swap != null) ActionButton(onClick = { sheet = "swap" }) { ActionText("Cambiar ejercicio") }
    }
    sheet?.let { s ->
        ExerciseSheet(app, e.name, e.original, { sheet = null }, swap?.takeIf { s == "swap" }?.let { f -> { r: String -> sheet = null; f(r) } })
    }
    e.suggestion?.let {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inset)).background(Palette.okSoft).padding(Space.group)) {
            Text(it, fontSize = Type.secondary)
        }
    }
    // Una cifra por fila, de Num.far sin encoger: se lee a un metro (decisión 1 de Gabriel; revisa la del 2026-11-18)
    val width = rememberTextWidth()
    val repsLabel = if (e.timed) "segundos" else "repeticiones"
    val step = if (e.timed) 5 else 1
    val weight = draft.weight.value.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth - Space.inCard * 2  // dentro del relleno de la tarjeta
        val wide = width(WIDEST, farStyle(Num.far))
        // − y + a los lados mientras «102,5» quepa entre ellos a Num.far; si no, debajo de la cifra, mitad y mitad
        val beside = wide + (Target.large + Space.row) * 2 <= room
        val size = farSize(wide, if (beside) room - (Target.large + Space.row) * 2 else room)
        Column(verticalArrangement = Arrangement.spacedBy(Space.group)) {
            FarRow("kg", beside, "Menos peso" to { draft.weight.value = stepWeight(draft.weight.value, -1) },
                "Más peso" to { draft.weight.value = stepWeight(draft.weight.value, 1) }) {
                WeightField(draft.weight, size)
            }
            FarRow(repsLabel, beside, "Menos $repsLabel" to { draft.reps.value = (draft.reps.value - step).coerceAtLeast(1) },
                "Más $repsLabel" to { draft.reps.value = (draft.reps.value + step).coerceAtMost(600) }) {
                // Control ajustable: TalkBack sube y baja un paso con el valor en voz (R9, WCAG 4.1.2)
                Text(amount(e, draft.reps.value), fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = size,
                    maxLines = 1, softWrap = false, modifier = Modifier.semantics {
                        contentDescription = repsLabel
                        progressBarRangeInfo = ProgressBarRangeInfo(draft.reps.value.toFloat(), 1f..600f)
                        setProgress { v -> draft.reps.value = v.roundToInt().coerceIn(1, 600); true }
                    })
            }
        }
    }
    if (e.barbell) weight?.let { w -> app.plates(w)?.let { Secondary(it) } }
    previous?.takeIf { e.done.none { it.set == setNo } }?.let { Secondary("La última vez: ${setText(it, e.timed)}") }
    // Tipo de serie: se usa poco, así que va en una fila que se abre, no entre las cifras y «Serie hecha» (R4 P-03 B).
    // Las de calentamiento y las descendentes se suman a las del plan y no cuentan para subir el peso
    val kind = draft.kind.value
    Fold("Tipo de serie", kind?.let { SET_KINDS[it] } ?: "Normal", startOpen = kind != null) {
        ChipRow {
            Chip(selected = kind == null, label = { Text("Normal") }, onClick = { draft.kind.value = null })
            SET_KINDS.forEach { (k, label) -> Chip(selected = kind == k, label = { Text(label) }, onClick = { draft.kind.value = k }) }
        }
    }
    if (today != null) ActionButton(onClick = remove) { ActionText("Borrar la serie") }  // el camino fijo de «Deshacer» (R4 P-02)
    next?.let {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = Palette.muted)) { append("Después: ") }
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.name) }
        }, Modifier.padding(top = Space.text), fontSize = Type.secondary, lineHeight = 20.sp)
    }
}

/** El estilo de una cifra a un metro: IBM Plex Mono 600, centrada y sin encoger. */
@Composable
private fun farStyle(size: TextUnit): TextStyle =
    LocalTextStyle.current.copy(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = size, textAlign = TextAlign.Center)

/**
 * El tamaño de una cifra a un metro: Num.far (64) crece con la letra del sistema, pero nunca más de lo que quepa en
 * `room` ni menos de 64 dp (R9: nunca por debajo de su tamaño base). `wide`: lo que mide la cifra más ancha a Num.far.
 */
@Composable
private fun farSize(wide: Dp, room: Dp): TextUnit {
    val floor = Num.far / LocalDensity.current.fontScale  // los 64 dp de base, en sp con la letra puesta
    if (wide <= room || wide <= 0.dp) return Num.far
    val fits = Num.far * (room / wide)
    return if (fits > floor) fits else floor
}

/** Un paso de peso: ± 2,5 kg sobre lo escrito (texto vacío: sin peso). */
private fun stepWeight(text: String, d: Int): String {
    val now = text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val v = if (d < 0) now?.minus(2.5) else (now ?: 0.0) + 2.5
    return if (v == null || v <= 0) "" else kg(v).removeSuffix(" kg")
}

/** El peso se escribe en la tarjeta, sin diálogo (R3b C2 B): «Listo» cierra el teclado y no apunta la serie. */
@Composable
private fun WeightField(weight: MutableState<String>, size: TextUnit) {
    val focus = LocalFocusManager.current
    val text = weight.value
    BasicTextField(text, { weight.value = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
        textStyle = farStyle(size).copy(color = Palette.text), singleLine = true, cursorBrush = SolidColor(Palette.ok),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "kg"
            if (text.isBlank()) stateDescription = "Sin peso"  // «—» a 64 no cabe y se confundía con el peso corporal
        },
        decorationBox = { field ->
            Box(contentAlignment = Alignment.Center) {
                if (text.isEmpty()) Text("—", fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = size, color = Palette.muted)
                field()
            }
        })
}

/**
 * Una cifra a un metro con − y + a los lados o, si «102,5» no cabe entre ellos, debajo, mitad y mitad (R4 P-03 B):
 * tarjeta de Radius.card, cifra de Num.far que no encoge y la unidad debajo.
 */
@Composable
private fun FarRow(unit: String, beside: Boolean, minus: Pair<String, () -> Unit>, plus: Pair<String, () -> Unit>,
                   value: @Composable () -> Unit) {
    val number = @Composable { m: Modifier ->
        Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.tight)) {
            value()
            Text(unit, fontSize = Type.label, color = Palette.muted)
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.card)).background(Palette.surface).padding(Space.inCard),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.row)) {
        if (beside) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
            StepButton(R.drawable.ic_minus, minus.first, Modifier, minus.second)
            number(Modifier.weight(1f))
            StepButton(R.drawable.ic_plus, plus.first, Modifier, plus.second)
        } else {
            number(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.row)) {
                StepButton(R.drawable.ic_minus, minus.first, Modifier.weight(1f), minus.second)
                StepButton(R.drawable.ic_plus, plus.first, Modifier.weight(1f), plus.second)
            }
        }
    }
}

/**
 * − o +: un paso al bajar el dedo y, manteniéndolo, otro a los 400 ms y uno cada 100 ms hasta soltar (R4 P-03): 40 kg
 * desde vacío en un gesto de 1,9 s en lugar de 16 toques (UX-R01-014). Nada de `combinedClickable`: su pulsación larga
 * sería otra acción. Con teclado o D-pad, Intro y espacio dan un paso, sin repetir.
 */
@Composable
private fun StepButton(@DrawableRes icon: Int, description: String, modifier: Modifier, step: () -> Unit) {
    val now = rememberUpdatedState(step)
    Box(
        modifier.defaultMinSize(Target.large, Target.large).clip(CircleShape).background(Palette.chip)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    now.value()
                    var wait = REPEAT_WAIT_MS
                    // null: nadie ha soltado en ese tiempo, así que otro paso; si se suelta o el gesto se cancela, para
                    while (withTimeoutOrNull(wait) { waitForUpOrCancellation() ?: Unit } == null) {
                        now.value()
                        wait = REPEAT_MS
                    }
                }
            }
            .onKeyEvent { ev ->
                val enter = ev.key == Key.Enter || ev.key == Key.NumPadEnter || ev.key == Key.Spacebar || ev.key == Key.DirectionCenter
                (enter && ev.type == KeyEventType.KeyUp).also { if (it) now.value() }
            }
            .focusable()
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
                onClick { now.value(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, 28.dp)
    }
}

/**
 * La barra de acción de la sesión (R3b C2): fija abajo, en la zona del pulgar, fuera del desplazamiento y sobre el fondo
 * de la pantalla. El aviso sube lo que mide para no taparla (R10w, conflicto 5).
 */
@Composable
private fun ActionBar(notices: Notices, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    DisposableEffect(notices) { onDispose { notices.liftedBy = 0.dp } }
    Column(Modifier.fillMaxWidth().background(Palette.bg)
        .onSizeChanged { notices.liftedBy = with(density) { it.height.toDp() } }
        .padding(horizontal = Space.screenX, vertical = Space.row),
        verticalArrangement = Arrangement.spacedBy(Space.row), content = content)
}

/** En el descanso, la barra lleva −15 s, +15 s y «Saltar» (el primario); con letra grande bajan de fila, no se cortan. */
@Composable
private fun RestActions(adjust: (Int) -> Unit, skip: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.row, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Space.row)) {
        SecondaryButton("−15 s", Modifier.heightIn(min = Target.large)) { adjust(-15) }
        SecondaryButton("+15 s", Modifier.heightIn(min = Target.large)) { adjust(15) }
        PrimaryButton("Saltar", Modifier.heightIn(min = Target.large), onClick = skip)
    }
}

@Composable
private fun RestView(app: BrivelApp, rest: RestState, e: StrengthExercise?, setNo: Int, logged: Pair<StrengthExercise, LoggedSet>?,
                     remove: (StrengthExercise, Int) -> Unit, rate: (Int) -> Unit) {
    val left = rememberLeft(app, rest.endsAt)
    val total = rest.seconds
    val ok = Palette.ok
    val track = Palette.chip
    val width = rememberTextWidth()
    // El reloj, de Num.far como las cifras de la serie, y el anillo crece con él: 4 × el reloj, sin pasar del ancho
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = Space.row), contentAlignment = Alignment.Center) {
        val size = farSize(width("0:00", farStyle(Num.far)), maxWidth)
        val ring = with(LocalDensity.current) { maxOf(220.dp, size.toDp() * 4).coerceAtMost(maxWidth) }
        Box(Modifier.size(ring).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 14.dp.toPx()
                drawArc(track, 0f, 360f, false, style = Stroke(w))
                drawArc(ok, -90f, 360f * left / total.coerceAtLeast(1), false, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%d:%02d".format(left / 60, left % 60), fontFamily = Mono, fontWeight = FontWeight.SemiBold,
                    fontSize = size, maxLines = 1, softWrap = false)
                Text("descanso de %d:%02d".format(total / 60, total % 60), color = Palette.muted, fontSize = Type.caption,
                    modifier = Modifier.padding(horizontal = Space.section))
            }
        }
    }
    logged?.let { (ex, s) ->
        Module(background = Palette.okSoft) {
            Secondary("${ex.name} · serie ${s.set} apuntada")
            Text(setText(s, ex.timed), fontSize = Type.headline, fontWeight = FontWeight.Bold)
            ActionButton(onClick = { remove(ex, s.set) }) { ActionText("Borrar la serie") }  // el camino fijo de «Deshacer» (R4 P-02)
            // Opcional: con lo que te quedaba, Brivel no sube el peso si fuiste más cerca del fallo de lo indicado
            ex.rir?.let {
                Secondary("¿Cuántas más podías hacer?")
                Row(horizontalArrangement = Arrangement.spacedBy(Space.row)) {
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
            Text("${it.name} · serie $setNo", fontSize = Type.headline, fontWeight = FontWeight.Bold)
            (it.done.firstOrNull { d -> d.set == setNo } ?: it.previous.firstOrNull { p -> p.set == setNo })
                ?.let { s -> Secondary("La última vez: ${setText(s, it.timed)}") }
        }
    }
}

@Composable
private fun RestBar(app: BrivelApp, rest: RestState) {
    val left = rememberLeft(app, rest.endsAt)
    val total = rest.seconds
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.screenX, vertical = Space.group).clip(CircleShape).background(Palette.text)
        .padding(horizontal = Space.screenX, vertical = Space.group), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.group)) {
        Text("Descanso", color = Palette.bg, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(Palette.muted)) {
            Box(Modifier.fillMaxWidth(left / total.coerceAtLeast(1).toFloat()).height(6.dp).background(Palette.ok))
        }
        Text("%d:%02d".format(left / 60, left % 60), color = Palette.bg, fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = Num.S)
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
            Text(e.name, fontSize = Type.body, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${e.done.size}/${e.sets}", fontFamily = Mono, fontSize = Type.label, color = Palette.muted)
        }
        e.superset?.let { Source("Superserie $it") }
        Row(Modifier.fillMaxWidth()) {
            listOf("SERIE" to 0.7f, "ANTERIOR" to 1.4f, if (e.timed) "PESO" to 1f else "kg" to 1f, (if (e.timed) "s" else "REPS") to 1f).forEachIndexed { i, (h, w) ->
                Text(h, Modifier.weight(w), fontWeight = FontWeight.SemiBold, color = Palette.muted, maxLines = 1, softWrap = false,
                    textAlign = if (i >= 2) TextAlign.Center else TextAlign.Start,
                    // fuera de la escala: las cabeceras parten de Type.caption y encogen hasta que quepan las cuatro columnas
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = Type.caption))  // fuera de la escala
            }
            Spacer(Modifier.width(36.dp))
        }
        for (n in 1..maxOf(e.sets, e.done.size)) {
            val today = e.done.firstOrNull { it.set == n }
            val before = e.previous.firstOrNull { it.set == n }
            val now = isCurrent && n == currentSet && today == null
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.badge)).clickable(onClickLabel = "Abrir la serie $n") { open(n) }
                .padding(vertical = Space.tight), verticalAlignment = Alignment.CenterVertically) {
                // La letra del tipo de serie (C, D o F) junto al número; TalkBack lee el nombre entero
                Text("$n" + (today?.kind?.let { " " + SET_KINDS.getValue(it).first() } ?: ""), Modifier.weight(0.7f)
                    .semantics { contentDescription = "Serie $n" + (today?.kind?.let { ", " + SET_KINDS.getValue(it).lowercase() } ?: "") }, fontFamily = Mono)
                Text(before?.let { setText(it, e.timed) } ?: "—", Modifier.weight(1.4f), fontFamily = Mono, fontSize = Type.label, color = Palette.muted,
                    style = LocalTextStyle.current.copy(hyphens = Hyphens.None))
                Cell(today?.let { weightText(it.weightKg) } ?: "—", today != null, now, Modifier.weight(1f))
                Cell(today?.let { amount(e, it.reps) } ?: "—", today != null, now, Modifier.weight(1f))
                Box(Modifier.padding(start = Space.text).size(30.dp).clip(RoundedCornerShape(Radius.cell))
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
    Box(modifier.padding(horizontal = Space.hair).clip(RoundedCornerShape(Radius.cell))
        .background(if (done) Palette.okSoft else if (now) Palette.surface else Palette.chip)
        .then(if (now) Modifier.border(2.dp, Palette.ok, RoundedCornerShape(Radius.cell)) else Modifier)
        .padding(vertical = Space.text), contentAlignment = Alignment.Center) {
        Text(text, fontFamily = Mono, color = if (done) Palette.text else Palette.muted, maxLines = 1, softWrap = false,
            // La regla del 2026-11-18 sigue en la tabla: las casillas encogen hasta caber (fuera de la escala)
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = if (text.length > 5) Type.caption else Type.label))  // fuera de la escala
    }
}

@Composable
private fun Finished(other: List<String>, close: () -> Unit) {
    Module(background = Palette.okSoft) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
            Glyph(R.drawable.ic_check, 22.dp, Palette.ok)
            SectionTitle("Sesión completa")
        }
        Secondary("Queda apuntada: la próxima vez Brivel te propone el peso con estas series.")
        other.forEach { Secondary(it) }
        PrimaryButton("Terminar", Modifier.fillMaxWidth(), onClick = close)
    }
}
