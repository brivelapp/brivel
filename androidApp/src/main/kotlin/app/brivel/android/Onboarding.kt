package app.brivel.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brivel.app.GoalKind
import app.brivel.app.HEALTH_NOTICE
import app.brivel.app.MIN_AGE
import app.brivel.app.PRIVACY_NOTE
import app.brivel.app.PRIVACY_URL
import androidx.compose.ui.platform.LocalUriHandler
import app.brivel.app.RaceInfo
import app.brivel.app.BrivelApp
import app.brivel.app.UserProfile
import app.brivel.app.ageAllowed
import app.brivel.app.dateLabel
import app.brivel.app.systemToday
import kotlinx.datetime.LocalDate

private val GOALS = listOf(
    GoalKind.RACE to ("Preparar una carrera" to "Con fecha: carrera, bici, natación, triatlón…"),
    GoalKind.FITNESS to ("Cardio y salud" to "Sobre todo cardio (unas 5 h a la semana) y 2 o 3 días de fuerza."),
    GoalKind.STRENGTH to ("Fuerza y músculo" to "Sobre todo pesas (3 o 4 días) y el cardio mínimo para la salud."),
)
private val OWN = GoalKind.OWN to ("Ya tengo mi rutina" to "Apuntas tus rutinas y tus series; Brivel guarda tu progreso.")
private val RACE_SPORTS = listOf("running" to "Carrera a pie", "cycling" to "Bici", "swimming_pool" to "Natación",
    "triathlon" to "Triatlón", "duathlon" to "Duatlón")

private const val QUESTIONS = 7  // objetivo, deportes, semana, fuerza, nivel, año y aviso de salud; sin plan, solo 3

/** Una pregunta por pantalla (lienzo de Pulso, 2026-11-03): atrás, progreso, la pregunta y «Siguiente» abajo. Sin atajos. */
@Composable
private fun Question(
    number: Int, title: String, subtitle: String?, onBack: (() -> Unit)?, next: String, nextEnabled: Boolean,
    onNext: () -> Unit, total: Int = QUESTIONS, content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = onBack != null) { onBack?.invoke() }  // el del sistema, como el botón (UX-R10a-006)
    // imePadding: con el teclado abierto, «Siguiente» sube por encima
    Column(Modifier.fillMaxSize().imePadding().padding(Space.screenX), verticalArrangement = Arrangement.spacedBy(Space.screenX)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(44.dp).clip(CircleShape).background(Palette.surface)) {
                Glyph(R.drawable.ic_chevron_left, label = "Atrás")
            }
            if (number > 0) Row(Modifier.weight(1f).semantics { contentDescription = "Paso $number de $total" },
                horizontalArrangement = Arrangement.spacedBy(Space.tight)) {
                repeat(total) { i ->
                    Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(Radius.mark)).background(if (i < number) Palette.ok else Palette.chip))
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.cards)) {
            Text(title, fontSize = Type.question, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
            subtitle?.let { Secondary(it) }
            content()
        }
        PrimaryButton(next, Modifier.fillMaxWidth(), nextEnabled, onNext)
    }
}

/**
 * Primera pantalla (R5 §P4, opción A): la portada de la web en el móvil. Marca, titular, la frase y un Hoy de ejemplo; abajo, en
 * la zona del pulgar, lo que se guarda y dónde, «Empezar», «Ya uso Brivel en otro dispositivo» y la política (CUMPLIMIENTO, 1).
 * Con la letra grande, lo de abajo va tras el contenido, en el mismo desplazamiento, para no comerse la pantalla.
 */
@Composable
private fun Welcome(app: BrivelApp, act: Act, onStart: () -> Unit, openPrivacy: () -> Unit) {
    var joining by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = joining) { joining = false }
    if (joining) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.screenX), verticalArrangement = Arrangement.spacedBy(Space.cards)) {
            Row { BackButton("Atrás") { joining = false } }
            SyncCard(app, act, 0, allowCreate = false, joinNow = true)
        }
        return
    }
    val big = LocalDensity.current.fontScale > 1.3f
    val top: @Composable ColumnScope.() -> Unit = {
        Text("brivel", fontSize = Type.title, fontWeight = FontWeight.ExtraBold, color = Palette.ok, modifier = Modifier.semantics { heading() })
        Text("El sistema operativo de tu cuerpo", fontSize = Type.display, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold)
        Text("Brivel te dice qué entrenar hoy y por qué, con tus datos: tu sueño, tu pulso y el tiempo que tienes de verdad.", fontSize = Type.body, color = Palette.muted)
        Module(Modifier.semantics(mergeDescendants = true) { contentDescription = "Ejemplo de Hoy" }) {
            Secondary("Ejemplo")
            Text("Hoy: rodaje suave, 52 min", fontSize = Type.headline, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Rodaje suave", fontWeight = FontWeight.Bold)
                Text("5:33-6:17 /km", fontFamily = Mono)
            }
            for ((zone, line) in listOf("Z1" to "Calentamiento · 10 min", "Z2" to "Principal · 37 min", "Z1" to "Vuelta a la calma · 5 min")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) { ZoneChip(zone); Text(line, fontSize = Type.secondary) }
            }
        }
    }
    val bottom: @Composable ColumnScope.() -> Unit = {
        RescueCard(app, act, 0)
        Text("Gratis, sin cuenta y con tus datos en este móvil.", fontSize = Type.secondary, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        PrimaryButton("Empezar", Modifier.fillMaxWidth(), onClick = onStart)
        ActionButton(onClick = { joining = true }, Modifier.align(Alignment.CenterHorizontally)) { ActionText("Ya uso Brivel en otro dispositivo") }
        WebLink("Política de privacidad", Modifier.align(Alignment.CenterHorizontally).heightIn(min = Target.min), Palette.muted, openPrivacy)
    }
    if (big) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.screenX), verticalArrangement = Arrangement.spacedBy(Space.cards)) { top(); bottom() }
    else Column(Modifier.fillMaxSize().padding(Space.screenX)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.cards)) { top() }
        Column(verticalArrangement = Arrangement.spacedBy(Space.row)) { bottom() }
    }
}

/**
 * Primera vez: bienvenida y una pregunta por pantalla hasta el aviso de salud. Con perfil, solo el objetivo. Las respuestas
 * sobreviven a girar y a que el sistema cierre la app (UX-R10a-004). Con [leave] («Cambiar objetivo», que no borra el que
 * hay), sin la portada, como en la web y en iOS: atrás desde la primera pregunta vuelve sin cambiar nada (UX-R10a-007,
 * R3c P1), y se llama también al guardar.
 */
@Composable
fun Onboarding(app: BrivelApp, act: Act, leave: (() -> Unit)? = null) {
    val hasProfile = app.hasPlanProfile  // sin días (venía sin plan): se pregunta todo
    var step by rememberSaveable { mutableIntStateOf(if (hasProfile || leave != null) 1 else 0) }
    var goal by rememberSaveable { mutableStateOf<GoalKind?>(null) }
    var race by rememberSaveable(stateSaver = jsonSaver<RaceInfo>()) { mutableStateOf(RaceInfo("", "running", "")) }
    var profile by rememberSaveable(stateSaver = jsonSaver<UserProfile>()) { mutableStateOf(app.data.profile ?: UserProfile()) }
    var accepted by rememberSaveable { mutableStateOf(false) }
    val links = LocalUriHandler.current
    val raceOk = goal != GoalKind.RACE || (race.name.isNotBlank() && runCatching { LocalDate.parse(race.date) }
        .getOrNull()?.let { it > systemToday() } == true)
    val year = profile.birthYear
    val ageOk = year != null && ageAllowed(year, systemToday().year)
    val own = goal == GoalKind.OWN  // sin plan: solo el año y el aviso de salud
    val total = if (own) 3 else QUESTIONS
    @Composable fun choice(kind: GoalKind, texts: Pair<String, String>) =
        Module(Modifier.selectable(goal == kind, role = Role.RadioButton) { goal = kind },
            accent = if (goal == kind) Palette.ok else null, background = if (goal == kind) Palette.okSoft else Palette.surface) {
            Text(texts.first, fontWeight = FontWeight.Bold, fontSize = Type.headline)
            Secondary(texts.second)
        }

    when (step) {
        0 -> Welcome(app, act, onStart = { step = 1 }, openPrivacy = { links.openUri(PRIVACY_URL) })
        1 -> Question(if (hasProfile) 0 else 1, "¿Cómo quieres usar Brivel?", "Podrás cambiarlo cuando quieras.",
            leave ?: if (hasProfile) null else ({ step = 0 }), if (hasProfile) "Guardar objetivo" else "Siguiente", goal != null && raceOk,
            { if (hasProfile) act.run { app.setGoal(goal!!, race.takeIf { goal == GoalKind.RACE }); leave?.invoke() } else step = if (own) 6 else 2 },
            total) {
            // Muestra B (2026-11-18): los objetivos con plan juntos y «sin plan» aparte, para que no parezca otro objetivo
            GroupTitle("Con un plan que Brivel ajusta cada día")
            GOALS.forEach { (kind, texts) ->
                // Elegida, la tarjeta se abre y pregunta dentro por la carrera: aparte, tres tarjetas más abajo, no se entendía
                // de qué era (Gabriel, 2026-12-31)
                if (kind == GoalKind.RACE && goal == kind) Module(accent = Palette.ok, background = Palette.okSoft) {
                    Column(Modifier.fillMaxWidth().selectable(true, role = Role.RadioButton) { }, verticalArrangement = Arrangement.spacedBy(Space.inCard)) {
                        Text(texts.first, fontWeight = FontWeight.Bold, fontSize = Type.headline)
                        Secondary(texts.second)
                    }
                    RaceFields(race) { race = it }
                } else choice(kind, texts)
            }
            GroupTitle("Sin plan")
            choice(OWN.first, OWN.second)
        }
        2 -> Question(2, "¿Qué deportes haces?", "Si no marcas nada, el plan es de caminar.", { step = 1 }, "Siguiente", true,
            { step = 3 }) {
            SportPicker(profile.cardio) { profile = profile.copy(cardio = it) }
        }
        3 -> Question(3, "¿Cuánto tiempo tienes cada día?", "Lo podrás cambiar cuando quieras.", { step = 2 }, "Siguiente",
            profile.days.values.any { it > 0 }, { step = 4 }) {
            Module { WeekBars(profile.days) { profile = profile.copy(days = it) } }
        }
        4 -> Question(4, "¿Dónde haces fuerza?", "La fuerza ayuda a cualquier deporte y a la salud.", { step = 3 }, "Siguiente", true,
            { step = 5 }) {
            ChoiceCards(STRENGTH_CHOICES, profile.strength) { profile = profile.copy(strength = it) }
        }
        5 -> Question(5, "¿Cuánto entrenas ahora?", "Para empezar a tu medida.", { step = 4 }, "Siguiente", true, { step = 6 }) {
            ChoiceCards(LEVEL_CHOICES, profile.level) { profile = profile.copy(level = it) }
        }
        6 -> Question(if (own) 2 else 6, "¿En qué año naciste?", if (own) "Hace falta para usar Brivel." else "Para calcular tus zonas de pulso.",
            { step = if (own) 1 else 5 }, "Siguiente", ageOk, { step = 7 }, total) {
            BirthYearField(year) { profile = profile.copy(birthYear = it) }
            if (year != null && year >= 1000 && !ageOk) Secondary("Hace falta tener al menos $MIN_AGE años.", Palette.caution)
        }
        else -> Question(if (own) 3 else 7, "Antes de empezar", null, { step = 6 }, if (own) "Empezar" else "Ver mi plan", accepted, {
            act.run {
                if (own) app.startWithoutPlan(profile.birthYear)
                else {
                    app.saveProfile(profile)
                    app.setGoal(goal!!, race.takeIf { goal == GoalKind.RACE })
                }
                leave?.invoke()
            }
        }, total) {
            Module(background = Palette.cautionSoft) { Secondary(HEALTH_NOTICE, Palette.text) }
            Row(Modifier.toggleable(accepted, role = Role.Checkbox) { accepted = it }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(accepted, null)
                Text("Lo he leído y entreno bajo mi responsabilidad", fontSize = Type.secondary)
            }
        }
    }
}

/** Lo que pregunta «Preparar una carrera», dentro de su tarjeta. */
@Composable
internal fun ColumnScope.RaceFields(race: RaceInfo, priorities: List<String> = listOf("A", "B", "C"), onChange: (RaceInfo) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    // El texto, aparte del número: con el número, la coma se borraba al teclearla y no se podía poner «42,2»
    var km by rememberSaveable { mutableStateOf(race.distanceKm?.toString()?.removeSuffix(".0")?.replace('.', ',') ?: "") }
    if (picking) DayPicker(race.date.ifEmpty { null }, { it > systemToday().toString() }, { picking = false }) { onChange(race.copy(date = it)) }
    OutlinedTextField(race.name, { onChange(race.copy(name = it)) }, label = { Text("Nombre de la carrera") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    FieldLabel("Deporte")
    ChipRow {
        RACE_SPORTS.forEach { (key, label) ->
            Chip(selected = race.sport == key, label = { Text(label) }, onClick = { onChange(race.copy(sport = key)) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.row)) {
        Text(if (race.date.isEmpty()) "Fecha" else dateLabel(race.date) + race.date.take(4).let { " de $it" }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = Type.body)
        ActionButton(onClick = { picking = true }) { ActionText(if (race.date.isEmpty()) "Elegir fecha" else "Cambiar") }
    }
    OutlinedTextField(km, { v ->
        km = v.filter { it.isDigit() || it == ',' || it == '.' }
        onChange(race.copy(distanceKm = km.replace(',', '.').toDoubleOrNull()))
    }, label = { Text("Distancia en km (opcional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
    if (race.sport == "running") SwitchRow(race.trail, { onChange(race.copy(trail = it)) }) { Text("Es por montaña (trail)", fontWeight = FontWeight.SemiBold, fontSize = Type.body) }
    FieldLabel("Prioridad")
    ChipRow {
        listOf("A" to "Principal", "B" to "Importante", "C" to "Preparatoria").filter { it.first in priorities }.forEach { (p, label) ->
            Chip(selected = race.priority == p, label = { Text(label) }, onClick = { onChange(race.copy(priority = p)) })
        }
    }
}
