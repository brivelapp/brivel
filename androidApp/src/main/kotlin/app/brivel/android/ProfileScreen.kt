package app.brivel.android

import app.brivel.app.toggleCardio
import androidx.compose.foundation.layout.FlowRow
import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.health.connect.client.PermissionController
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.brivel.app.HEALTH_NOTICE
import app.brivel.app.INTERVALS_ACCESS
import app.brivel.app.PRIVACY_NOTE
import app.brivel.app.PRIVACY_URL
import app.brivel.app.SOURCE_URL
import app.brivel.app.TERMS_URL
import androidx.compose.ui.platform.LocalUriHandler
import app.brivel.app.BrivelApp
import app.brivel.app.PERMISSION_HEALTH_CONNECT_DENIED
import app.brivel.app.PERMISSION_HEALTH_CONNECT_MISSING
import app.brivel.app.PERMISSION_INSTALL_HEALTH_CONNECT
import app.brivel.app.PERMISSION_NOTIFICATIONS_DENIED
import app.brivel.app.PERMISSION_OPEN_HEALTH_CONNECT
import app.brivel.app.PERMISSION_OPEN_SETTINGS
import app.brivel.app.healthReadNote
import app.brivel.app.UserProfile
import app.brivel.app.MIN_AGE
import app.brivel.app.ageAllowed
import app.brivel.app.systemToday
import app.brivel.app.goalLabel
import app.brivel.app.GoalKind
import app.brivel.app.RESCUE_DISCARD
import app.brivel.app.RESCUE_SAVE
import app.brivel.app.RESCUE_SAVED
import app.brivel.app.RESCUE_TITLE
import app.brivel.app.RaceInfo
import app.brivel.app.dateLabel
import app.brivel.app.weekTimeText

/** «3 días · 2 h 30 min»: los días con minutos y el total de la semana. */
private fun weekLine(days: Map<String, Int>): String {
    val on = days.values.filter { it > 0 }
    if (on.isEmpty()) return "Sin días puestos"
    return "${on.size} ${if (on.size == 1) "día" else "días"} · ${weekTimeText(days)}"
}

/**
 * Guardar `text` en un archivo («Guardar como»), no como texto en un Intent: con actividades, el JSON pasaba del límite de
 * Binder (~1 MB) y la app se cerraba (UX-R10a-030). Se escribe fuera del hilo principal. Se lanza con el nombre propuesto.
 */
@Composable
fun rememberSaveFile(act: Act, done: String, text: () -> String): ManagedActivityResultLauncher<String, Uri?> {
    val context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) act.suspend(done) {
            withContext(Dispatchers.IO) {
                val out = context.contentResolver.openOutputStream(uri) ?: error("No se ha podido guardar el archivo")
                out.use { it.write(text().encodeToByteArray()) }
            }
        }
    }
}

/** Lo guardado que no se pudo leer (núcleo: Rescue.kt): en Hoy y, si no se salvó ni el perfil, en la bienvenida. */
@Composable
fun RescueCard(app: BrivelApp, act: Act, @Suppress("UNUSED_PARAMETER") version: Int) {
    val text = app.rescueText ?: return
    val save = rememberSaveFile(act, RESCUE_SAVED) { app.rescueJson().orEmpty() }
    Callout(RESCUE_TITLE, text, RESCUE_SAVE, { save.launch(app.rescueFileName()) }, { act.run { app.forgetRescue() } }, RESCUE_DISCARD)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileTab(app: BrivelApp, version: Int, act: Act, nav: Nav, openGoal: () -> Unit = {}) {
    val context = LocalContext.current
    var draft by remember(version) { mutableStateOf(app.data.profile ?: UserProfile()) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val export = rememberSaveFile(act, "Datos exportados") { app.exportJson() }
    // La ruta vive en Root (Nav.kt): «week», «goal» o «gear»; Ajustes es «settings», y cada fila abre su página
    // («settings/health»: health, intervals, garmin, sync, notice, about). Atrás, de Root
    val route = nav.shownPage(Tab.PERFIL)
    val settings = route?.substringBefore('/') == "settings"
    val page = route?.takeIf { settings }?.substringAfter('/', "")?.ifEmpty { null }
    fun go(route: String) = nav.open(Tab.PERFIL, route)
    // Perfil, Ajustes y cada página de Ajustes guardan su desplazamiento por separado: una página ya no se abre desplazada
    // como la lista (UX-R11-005), y al volver, la lista sigue donde estaba (UX-R10a-002)
    val keep = rememberSaveableStateHolder()
    // Se guarda solo: cada cambio rehace el plan al momento (lienzo de Pulso, opción B)
    fun save(p: UserProfile) {
        draft = p
        act.run { app.saveProfile(p) }
    }
    // Tu semana, Objetivo y el material tienen su pantalla (revisión de los desplegables, 2026-11-23)
    val screen = if (settings) null else route
    if (!settings && screen != null) {
        when (screen) {
            "week" -> SubScreen("Tu semana", nav::back) {
                WeekBars(draft.days) { save(draft.copy(days = it)) }
                Secondary("Sin minutos, ese día es de descanso.")
            }
            "goal" -> SubScreen("Objetivo", nav::back) {
                Module {
                    Text(app.data.goal?.let { goalLabel(it) } ?: "Sin objetivo", fontSize = Type.title, fontWeight = FontWeight.ExtraBold)
                    Secondary("El plan se rehace al momento si lo cambias.")
                }
                TonalButton(onClick = openGoal, Modifier.fillMaxWidth()) { Text("Cambiar objetivo") }
                OtherRaces(app, act)
            }
            else -> SubScreen("Zapatillas y bicis", nav::back) { GearCard(app, act, version) }
        }
        return
    }
    keep.SaveableStateProvider(route.orEmpty()) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY), verticalArrangement = Arrangement.spacedBy(Space.cards)) {
        if (!settings) {
            ScreenTitle("Perfil", trailing = {
                IconButton(onClick = { go("settings") }, modifier = Modifier.size(48.dp).clip(CircleShape).background(Palette.chip)
                    .semantics { contentDescription = "Ajustes" }) { Glyph(R.drawable.ic_settings, 22.dp) }
            })
            // Por secciones (2026-11-23): una fila por dato con su valor; al tocarla se cambia ahí mismo y se guarda solo.
            // Sin plan, deportes, semana, fuerza y nivel no cambian nada: se preguntan si un día pide un plan
            if (app.data.goal?.kind != GoalKind.OWN) {
                // Revisión de los desplegables (2026-11-23): lo que se elige, aquí mismo con ✓; Tu semana, en su pantalla
                Fold("Deportes", draft.cardio.mapNotNull { CARDIO_LABEL[it] }.joinToString(", ").ifEmpty { "Solo caminar" }) {
                    CheckList(CARDIO_LABEL.map { (k, l) -> Triple(k, l, null) }, draft.cardio) { save(draft.copy(cardio = toggleCardio(draft.cardio, it))) }
                }
                RowButton("Tu semana", weekLine(draft.days)) { go("week") }
                Fold("Fuerza", STRENGTH_CHOICES.firstOrNull { it.first == draft.strength }?.second) {
                    CheckList(STRENGTH_CHOICES.map { Triple(it.first, it.second, it.third) }, listOf(draft.strength)) { save(draft.copy(strength = it)) }
                }
                Fold("Tu nivel", LEVEL_CHOICES.firstOrNull { it.first == draft.level }?.second) {
                    CheckList(LEVEL_CHOICES.map { Triple(it.first, it.second, it.third) }, listOf(draft.level)) { save(draft.copy(level = it)) }
                }
            }
            Fold("Año de nacimiento", draft.birthYear?.toString() ?: "Sin poner") {
                Module {
                    var year by remember(version) { mutableStateOf(draft.birthYear) }
                    BirthYearField(year, label = "Para calcular tus zonas de pulso") { y ->
                        year = y
                        if (y != null && ageAllowed(y, systemToday().year)) save(draft.copy(birthYear = y))
                    }
                    if (year != null && year!! >= 1000 && !ageAllowed(year!!, systemToday().year)) Secondary("Hace falta tener al menos $MIN_AGE años.", Palette.caution)
                }
            }
            // «Cambiar objetivo» vive aquí desde el 2026-11-23 (antes, «Tu objetivo» en Hoy)
            app.data.goal?.let { goal -> RowButton("Objetivo", goalLabel(goal)) { go("goal") } }
            RowButton("Zapatillas y bicis", remember(version) { app.gear().rows.size }.let { n -> when (n) { 0 -> "Ninguna todavía"; 1 -> "1 en tu material"; else -> "$n en tu material" } }) { go("gear") }
            Spacer(Modifier.height(24.dp))
            return@Column
        }
        val title = when (page) {
            "health" -> "Health Connect"; "intervals" -> "intervals.icu"; "garmin" -> "Garmin Connect™"
            "sync", "join" -> "Otros dispositivos"; "notice" -> "Aviso de salud"; "about" -> "Sobre Brivel"; else -> "Ajustes"
        }
        // Abierto desde otra pestaña (Progreso › «Ir a Ajustes», un widget de Hoy › Health Connect), vuelve a ella
        val up = if (page != null && route != nav.entry) "Ajustes" else (nav.from ?: Tab.PERFIL).name.lowercase().replaceFirstChar { it.uppercase() }
        ScreenTitle(title, leading = { BackButton("Volver a $up", nav::back) })
        when (page) {
            "health" -> HealthCard(app, act, version)
            "intervals" -> {
                IntervalsCard(app, act, version)
                Module {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            SectionTitle("Renombrar mis actividades")
                            Secondary("Les pone un título que dice lo que fueron.")
                        }
                        Switch(checked = draft.renameActivities, onCheckedChange = { save(draft.copy(renameActivities = it)) })
                    }
                }
            }
            "garmin" -> GarminCard(app, act, version)
            "sync" -> SyncCard(app, act, version)
            "join" -> SyncCard(app, act, version, joinNow = true)  // «Unirlo», del aviso del 401
            "notice" -> Module { Secondary(HEALTH_NOTICE) }
            "about" -> Module {
                Text("Gratis y de código abierto (AGPL-3.0). Sin pagos, sin anuncios.", fontSize = Type.body)
                Secondary(PRIVACY_NOTE)
                val links = LocalUriHandler.current
                WebLink("Política de privacidad") { links.openUri(PRIVACY_URL) }
                WebLink("Términos") { links.openUri(TERMS_URL) }
                WebLink("Código fuente") { links.openUri(SOURCE_URL) }
            }
            else -> {
                val health = app.data.health != null
                SettingsGroup("Conexiones") {
                    SettingsRow("Health Connect", if (health) "Conectado" else "Sin conectar", health) { go("settings/health") }
                    SettingsRow("Garmin Connect™",
                        if (app.garminNeedsConsent) "En pausa" else if (app.garminConnected) "Conectado" else "Sin conectar",
                        app.garminConnected && !app.garminNeedsConsent) { go("settings/garmin") }
                    val linked = app.linkedAthlete != null
                    SettingsRow("intervals.icu", if (linked) "Conectado" else "Sin conectar", linked) { go("settings/intervals") }
                }
                SettingsGroup("Avisos") { ReminderCard(app, act, version) }
                SettingsGroup("Tus datos") {
                    val synced = app.syncCode != null && !app.syncNeedsConsent
                    SettingsRow("Otros dispositivos",
                        if (app.syncNeedsConsent) "En pausa" else if (app.syncCode != null) "Sincronizado" else "Solo aquí", synced) { go("settings/sync") }
                    SettingsRow("Exportar mis datos") { export.launch(app.exportFileName()) }
                    SettingsRow("Borrar mis datos", color = Palette.danger) { confirmDelete = true }
                }
                SettingsGroup("Sobre Brivel") {
                    SettingsRow("Aviso de salud") { go("settings/notice") }
                    SettingsRow("Privacidad, términos y código") { go("settings/about") }
                }
                Secondary("Brivel " + context.packageManager.getPackageInfo(context.packageName, 0).versionName)
            }
        }
        Spacer(Modifier.height(24.dp))
    } }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false }, containerColor = Palette.surface,
            title = { Text("¿Borrar todos tus datos?") },
            text = { Text(app.deleteAllText("móvil")) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; act.suspend("Datos borrados") { app.deleteAllAndDisconnect() } }) { Text("Borrar", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } })
    }
}

/** Carreras preparatorias (B o C) antes de la principal: el plan afina unos días antes y recupera después. */
@Composable
internal fun OtherRaces(app: BrivelApp, act: Act) {
    val goal = app.data.goal ?: return
    val main = goal.race?.takeIf { goal.kind == GoalKind.RACE } ?: return
    var adding by rememberSaveable { mutableStateOf(false) }
    var extra by rememberSaveable(stateSaver = jsonSaver<RaceInfo>()) { mutableStateOf(RaceInfo("", main.sport, "", "C")) }
    SectionTitle("Otras carreras antes de ${main.name}")
    goal.otherRaces.forEach { r ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, fontWeight = FontWeight.Medium)
                Secondary("${dateLabel(r.date)} · ${if (r.priority == "B") "importante" else "de preparación"}")
            }
            ActionButton(onClick = { act.run { app.removeRace(r.date) } }) { ActionText("Quitar") }
        }
    }
    if (adding) {
        RaceForm(extra) { extra = it }
        ChipRow {
            PrimaryButton("Añadir") { act.run("Carrera añadida") { app.addRace(extra); adding = false; extra = RaceInfo("", main.sport, "", "C") } }
            SecondaryButton("Cancelar") { adding = false }
        }
    } else {
        Secondary("El plan afina unos días antes de cada una y te deja recuperar después. Elige importante (B) o de preparación (C).")
        TonalButton(onClick = { adding = true }) { Text("Añadir otra carrera") }
    }
}

/** Recordatorio diario opcional: apagado por defecto, a la hora que elijas, solo con lo que toca ese día. */
@Composable
private fun ReminderCard(app: BrivelApp, act: Act, @Suppress("UNUSED_PARAMETER") version: Int) {
    val context = LocalContext.current
    fun set(hour: Int?) = act.run { app.setReminder(hour); scheduleReminder(context, hour) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) set(8) else act.show(PERMISSION_NOTIFICATIONS_DENIED, PERMISSION_OPEN_SETTINGS) { openNotificationSettings(context) }
    }
    val hour = app.data.reminderHour
    Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = Space.screenY, vertical = Space.text)) {  // fila dentro del grupo «Avisos»
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.group)) {
            Box(Modifier.weight(1f)) { SectionTitle("Recordatorio diario") }
            Switch(checked = hour != null, onCheckedChange = { on ->
                when {
                    !on -> set(null)
                    Build.VERSION.SDK_INT >= 33 && !canNotify(context) -> request.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> set(8)
                }
            })
        }
        if (hour != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A las", fontSize = Type.secondary)
            IconButton(onClick = { set((hour + 23) % 24) }) { Glyph(R.drawable.ic_minus, 20.dp, label = "Una hora antes") }
            Text("${hour.toString().padStart(2, '0')}:00", fontFamily = Mono)
            IconButton(onClick = { set((hour + 1) % 24) }) { Glyph(R.drawable.ic_plus, 20.dp, label = "Una hora después") }
        }
        if (hour != null) MoreInfo("¿Cuándo avisa?", "Un aviso con la sesión del día. Los días de descanso o con todo hecho no avisa.")
    }
}

/** Health Connect: los datos del reloj y la báscula sin intervals.icu (solo lectura, en el propio móvil). */
@Composable
private fun HealthCard(app: BrivelApp, act: Act, version: Int) {  // version: redibuja tras cada acción
    val context = LocalContext.current
    val reader = remember { HealthConnectReader(context) }
    // Permisos que faltan: los de los datos añadidos después de conectar (oxígeno, respiración, grasa corporal…)
    var missing by remember { mutableStateOf(emptySet<String>()) }  // no se guarda: se lee de Health Connect
    LaunchedEffect(version) { missing = if (reader.available) reader.permissions - reader.granted() else emptySet() }
    var denied by rememberSaveable { mutableStateOf(false) }  // negó todo: el mensaje con salida a Health Connect (UX T6, P12)
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        denied = granted.isEmpty()
        if (granted.isNotEmpty()) act.suspend("Datos de Health Connect leídos") { reader.sync(app) }
    }
    Module {
        val health = app.data.health
        if (health != null) {
            StateLine("Estado", "Conectado", ok = true)
            StateLine("Leído", "${health.days.size} días · ${health.workouts.size} entrenos")
            StateLine("Al día", health.syncedAt)
            MoreInfo("¿Qué lee exactamente?", HEALTH_READS)
            ChipRow {
                PrimaryButton("Actualizar ahora") { act.suspend("Datos actualizados") { reader.sync(app) } }
                TonalButton(onClick = { act.run { app.clearHealth() } }) { Text("Desconectar") }
            }
            if (missing.isNotEmpty()) {
                Secondary("Brivel ya puede leer también las fases del sueño, el oxígeno en sangre, la respiración y la grasa corporal. Necesita tu permiso.")
                TonalButton(onClick = { request.launch(missing) }) { Text("Dar permiso a los datos nuevos") }
            }
        } else if (reader.available) {
            Text(healthReadNote("Health Connect", "móvil"), fontSize = Type.body)
            MoreInfo("¿Qué lee exactamente?", HEALTH_READS)
            PrimaryButton("Conectar Health Connect") { request.launch(reader.permissions) }
        } else {
            Secondary(PERMISSION_HEALTH_CONNECT_MISSING)
            PrimaryButton(PERMISSION_INSTALL_HEALTH_CONNECT) { installHealthConnect(context) }
        }
        if (denied && reader.available) {
            Secondary(PERMISSION_HEALTH_CONNECT_DENIED, Palette.caution)
            TonalButton(onClick = { openHealthConnect(context) }) { Text(PERMISSION_OPEN_HEALTH_CONNECT) }
        }
    }
}

@Composable
private fun IntervalsCard(app: BrivelApp, act: Act, @Suppress("UNUSED_PARAMETER") version: Int) {
    val context = LocalContext.current
    Module {
        val linked = app.linkedAthlete
        if (linked != null) {
            StateLine("Estado", "Conectado", ok = true)
            StateLine("Cuenta", linked)
            app.data.cache?.let { StateLine("Al día", it.syncedAt) }
            ChipRow {
                PrimaryButton("Actualizar ahora") { act.suspend("Datos actualizados") { app.sync() } }
                TonalButton(onClick = { act.suspend("intervals.icu desvinculado") { app.disconnectIntervals() } }) { Text("Desconectar") }
            }
        } else {
            Text("Gratis; recoge los datos de cualquier reloj.", fontSize = Type.body)
            MoreInfo("¿Qué relojes?", "intervals.icu recoge los datos de Garmin, Polar, Coros, Suunto, Wahoo y otros. Inicia sesión allí y da permiso a Brivel.")
            Secondary(INTERVALS_ACCESS)
            PrimaryButton("Conectar con intervals.icu") {
                act.suspend(null) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.startIntervals("brivel://intervals"))))
                }
            }
        }
    }
}

private const val HEALTH_READS = "Tu sueño y sus fases, tu variabilidad del pulso, tu pulso en reposo, tu oxígeno en sangre, tu respiración, tu peso, " +
    "tu grasa corporal, tus pasos y tus entrenamientos, de cualquier reloj o app que escriba allí. Solo lectura. " +
    "Los permisos se cambian en Ajustes → Health Connect."

/** Un grupo de Ajustes: título pequeño y una tarjeta con sus filas. */
@Composable
private fun SettingsGroup(title: String, rows: @Composable ColumnScope.() -> Unit) {
    GroupTitle(title)
    // Entre filas, 1 dp del fondo de chip: la raya de iOS y la web
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.group)).background(Palette.chip), verticalArrangement = Arrangement.spacedBy(1.dp), content = rows)  // fuera de la escala: la raya
}

/** Una fila de Ajustes: punto de estado, nombre y estado en una palabra; se toca entera. */
@Composable
private fun SettingsRow(name: String, state: String? = null, on: Boolean = false, color: Color = Palette.text, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Palette.surface).heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = Space.screenY),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
        if (state != null) Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) Palette.ok else Palette.chip))
        // En flujo: con letra grande, «Conectado» aplastaba el nombre («Health / Con- / nect»); ahora baja debajo
        FlowRow(Modifier.weight(1f).padding(vertical = Space.row), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Text(name, color = color, fontWeight = FontWeight.SemiBold, fontSize = Type.body, modifier = Modifier.padding(end = Space.inCard))
            if (state != null) Text(state, color = if (on) Palette.ok else Palette.muted, fontSize = Type.label,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
        }
        Glyph(R.drawable.ic_chevron_right, 18.dp, Palette.muted)
    }
}

/** «Estado · Conectado»: etiqueta a la izquierda, dato a la derecha. */
@Composable
private fun StateLine(label: String, value: String, ok: Boolean = false) {
    TitleRow {
        Text(label, color = Palette.muted, fontSize = Type.secondary, modifier = Modifier.padding(end = Space.inCard))
        Text(value, color = if (ok) Palette.ok else Palette.text, fontSize = Type.secondary,
            fontWeight = if (ok) FontWeight.Bold else FontWeight.Normal, fontFamily = if (ok) null else Mono)
    }
}

/** Lo largo, plegado: una línea basta para la mayoría y quien quiera el detalle lo abre. */
@Composable
private fun MoreInfo(title: String, text: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionButton(onClick = { open = !open }) { ActionText(if (open) "Ocultar" else title) }
    if (open) Secondary(text)
}
