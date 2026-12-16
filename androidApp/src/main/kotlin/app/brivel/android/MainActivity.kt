package app.brivel.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import app.brivel.app.BrivelApp
import app.brivel.app.GarminException
import app.brivel.app.UNEXPECTED_TEXT
import app.brivel.app.userMessage
import app.brivel.app.systemToday
import app.brivel.sync.SYNC_REJOIN_ACTION
import app.brivel.sync.SyncException
import app.brivel.sync.isSyncUnlinked
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MainActivity : ComponentActivity() {
    /** Sube cada vez que vuelve de Garmin (brivel://garmin): Root recoge entonces la conexión. */
    private val garminReturns = mutableIntStateOf(0)
    /** La dirección de vuelta de intervals.icu (brivel://intervals?code=…&state=…): Root termina de conectar. */
    private val intervalsReturn = mutableStateOf<String?>(null)
    /** Una subpantalla pedida por una notificación (brivel://entrenar/record): Root la abre. */
    private val opening = mutableStateOf<Opening?>(null)

    private fun fromBrowser(intent: Intent?) {
        val uri = intent?.data?.takeIf { it.scheme == "brivel" } ?: return
        when (uri.host) {
            "garmin" -> garminReturns.intValue += 1
            "intervals" -> intervalsReturn.value = uri.toString()
            else -> opening.value = Opening("${uri.host}${uri.path.orEmpty()}")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        fromBrowser(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) fromBrowser(intent)
        // Iconos de la barra de estado claros u oscuros según el modo del sistema
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        val app = Core.get(this)
        setContent { BrivelTheme { Root(app, garminReturns.intValue, intervalsReturn.value, opening.value) } }
    }
}

/** El núcleo, uno por proceso: lo comparten las pantallas y el servicio que graba con el GPS (Recording.kt). */
object Core {
    @Volatile private var app: BrivelApp? = null

    fun get(context: android.content.Context): BrivelApp = app ?: synchronized(this) {
        app ?: BrivelApp(PrefsStore(context.applicationContext), KeystoreStore(context.applicationContext), { systemToday() }).also {
            it.utcOffsetSeconds = { epoch -> java.util.TimeZone.getDefault().getOffset(epoch * 1000) / 1000 }
            app = it
        }
    }
}

/** Ejecuta una acción, refresca las pantallas y enseña el error si lo hay. */
class Act(val app: BrivelApp, private val scope: CoroutineScope, val notices: Notices,
          private val refresh: () -> Unit, val openStrength: (date: String) -> Unit = {},
          /** La pantalla de unirse con el código (Ajustes › Otros dispositivos), que abre «Unirlo» del aviso del 401 (UX T6, P8). */
          private val openJoin: () -> Unit = {},
          /** El editor de rutina a pantalla completa ("" la nueva), desde Rutinas y desde Hoy (decisión 6 del director). */
          val openRoutine: (id: String) -> Unit = {}) {
    fun show(text: String?, action: String? = null, onAction: () -> Unit = {}) =
        notices.show(text ?: UNEXPECTED_TEXT, action, onAction)

    /** Un fallo: su texto ya viene en llano del núcleo. Si el dispositivo ya no está unido (401), con «Unirlo» (UX T6, P8). */
    fun fail(e: Exception) =
        if (isSyncUnlinked(e)) show(e.message, SYNC_REJOIN_ACTION, openJoin) else show(userMessage(e))

    /**
     * Una acción del usuario. Si el núcleo la puede deshacer, el aviso es el suyo con «Deshacer» (UX T2, R4 P-02); si
     * no, `success`, y sin texto cierra el aviso que hubiera. `next`: adónde va el foco si lo pulsado desaparece (R4 P-08).
     */
    fun run(success: String? = null, next: FocusRequester? = null, block: () -> Unit) {
        app.forgetUndo()  // si después hay undoText, es de esta acción
        notices.show(null)
        done(next) {
            block()
            val undo = app.undoText
            if (undo != null) notices.show(undo, "Deshacer") { done(next) { show(app.undo()) } } else success?.let { show(it) }
        }
    }

    fun run(block: () -> Unit) = run(null, null, block)

    // «Deshacer» entra aquí sin forgetUndo, que borraría lo que va a deshacer
    private fun done(next: FocusRequester?, block: () -> Unit) {
        try {
            block()
            syncSoon()
        } catch (e: Exception) {
            fail(e)
        }
        refresh()
        // Tras pintar, cuando ya está lo nuevo («No la hice» en lugar de «La he hecho»). Solo con teclado o D-pad: al
        // tacto, Compose no da el foco a un botón. Si el destino no está (ordenando los widgets, «Listo» sustituye a
        // «Añadir a Hoy»), no hay adónde llevarlo y el foco se queda como lo deje Compose
        next?.let { scope.launch { withFrameNanos { }; runCatching { it.requestFocus() } } }
    }

    fun suspend(success: String? = null, block: suspend () -> Unit) {
        app.forgetUndo()  // las asíncronas no se deshacen
        notices.show(null)
        scope.launch {
            try {
                block()
                success?.let { show(it) }
                syncSoon()
            } catch (e: Exception) {
                fail(e)
            }
            refresh()
        }
    }

    private var pending: Job? = null

    /** Con la sincronización activada, sube los cambios poco después (varios seguidos, de una vez). Sin red, calla. */
    fun syncSoon() {
        scope.launch { runCatching { app.retireFromWatch() } }  // sin red, se reintenta en el próximo cambio o al abrir
        if (app.syncCode == null) return
        pending?.cancel()
        pending = scope.launch {
            delay(1500)
            try {
                app.syncDevices()?.let { show(it) }
            } catch (e: SyncException) {
                fail(e)
            } catch (_: Exception) {
                // sin conexión: se sube en el próximo cambio o al abrir la app
            }
            refresh()
        }
    }

    fun syncNow() {
        pending?.cancel()
        scope.launch {
            try { show(app.syncDevices() ?: "Sincronizado") } catch (e: Exception) { fail(e) }
            refresh()
        }
    }
}

/** La dirección de la sesión de fuerza de un día (brivel://entrenar/fuerza/2026-11-16), como en la web. */
private const val STRENGTH_ROUTE = "entrenar/fuerza/"

private val TABS = listOf("Hoy" to R.drawable.ic_tab_today, "Calendario" to R.drawable.ic_tab_calendar,
    "Entrenar" to R.drawable.ic_sport_strength, "Progreso" to R.drawable.ic_tab_progress, "Perfil" to R.drawable.ic_tab_profile)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Root(app: BrivelApp, garminReturns: Int = 0, intervalsReturn: String? = null, opening: Opening? = null) {
    var version by remember { mutableIntStateOf(0) }  // no se guarda: cuenta los cambios para recalcular las pantallas
    // La pestaña y la subpantalla de cada una (Nav.kt): sobreviven a girar y a cambiar de pestaña (UX-R10a-001, 002)
    val nav = rememberNav()
    // Sesión de fuerza abierta, a pantalla completa. Si el sistema cerró la app con un descanso en marcha, al abrirla se
    // vuelve a él (R4 P-05): el descanso lo guarda el núcleo
    var strengthDate by rememberSaveable {
        mutableStateOf(app.todayScreen().day.date.takeIf { d -> app.rest(d)?.let { it.endsAt > app.nowMillis() } == true })
    }
    // El editor de rutina ("" la nueva): modal, sin pestañas, que borrarían lo escrito al cambiar de una a otra (decisión 6)
    var editingRoutine by rememberSaveable { mutableStateOf<String?>(null) }
    // «Cambiar objetivo»: la pregunta encima, sin borrar el objetivo hasta guardar otro; atrás lo deja como estaba (UX-R10a-007)
    var changingGoal by rememberSaveable { mutableStateOf(false) }
    val tabs = rememberSaveableStateHolder()  // cada pestaña guarda su desplazamiento y lo abierto al cambiar a otra
    val scope = rememberCoroutineScope()
    val notices = remember { Notices(scope) }
    val act = remember { Act(app, scope, notices, { version += 1 }, { strengthDate = it },
        { nav.open(Tab.PERFIL, "settings/join") }) { editingRoutine = it } }
    val context = LocalContext.current

    // Datos frescos sin pulsar nada: intervals.icu, Health Connect y Garmin si están conectados, y después lo que
    // cambiaron los otros dispositivos (también sube lo recién llegado). Sin red, la copia guardada
    var refreshing by remember { mutableStateOf(false) }  // no se guarda: dura lo que la lectura
    val refreshLock = remember { Mutex() }  // al volver a la app y al deslizar a la vez: una lectura detrás de otra
    suspend fun refreshAll() = refreshLock.withLock {
        if (app.linkedAthlete != null) runCatching { app.sync() }
        if (app.data.health != null) runCatching { HealthConnectReader(context).sync(app) }
        // Solo lo que responde el relevo (desconectado desde Garmin Connect); sin conexión, en la próxima vez
        runCatching { app.retireFromWatch() }
        (runCatching { app.pullGarmin() }.exceptionOrNull() as? GarminException)?.message?.let { act.show(it) }
        runCatching { app.syncDevices() }.getOrNull()?.let { act.show(it) }
        version += 1
    }
    LaunchedEffect(Unit) { scheduleReminder(context, app.data.reminderHour) }  // por si el sistema quitó la alarma
    // Al abrir y cada vez que se vuelve a la app
    LifecycleResumeEffect(Unit) {
        val job = scope.launch { refreshAll() }
        onPauseOrDispose { job.cancel() }
    }
    // De vuelta de la pantalla de permisos de Garmin
    LaunchedEffect(garminReturns) {
        if (garminReturns > 0) act.suspend("Garmin conectado: los datos llegan cuando sincronices el reloj") { app.finishGarmin() }
    }
    // De vuelta de intervals.icu con el código
    LaunchedEffect(intervalsReturn) {
        intervalsReturn?.let { act.suspend("intervals.icu conectado") { app.finishIntervals(it) } }
    }
    // Desde una notificación: la subpantalla que pide (la de grabar, UX-R10a-021) o la sesión de fuerza del descanso
    LaunchedEffect(opening) {
        val route = opening?.route ?: return@LaunchedEffect
        if (route.startsWith(STRENGTH_ROUTE)) strengthDate = route.removePrefix(STRENGTH_ROUTE) else nav.open(route)
    }

    val onboarding = version >= 0 && app.needsOnboarding  // version: se recalcula tras cada acción
    val fullScreen = onboarding || changingGoal || strengthDate != null || editingRoutine != null  // sin pestañas; cada una con su atrás
    // Atrás cierra la subpantalla y, en la raíz de una pestaña que no es Hoy, vuelve a Hoy (UX-R10a-008). En Hoy sin nada
    // abierto no se registra: el atrás es del sistema, sale de la app y tiene su animación de atrás predictivo
    BackHandler(enabled = !fullScreen && nav.canGoBack) { nav.back() }
    CompositionLocalProvider(LocalNotices provides notices) { Scaffold(
        containerColor = Palette.bg,
        snackbarHost = { NoticeHost(notices) },  // en el Scaffold raíz: encima de la sesión de fuerza y de cualquier subpantalla
        bottomBar = {
            // Cinco pestañas: con letra grande, «Calendario» se cortaba. Todas encogen a la vez hasta que quepa la más larga
            val width = rememberTextWidth()
            // fuera de la escala: la etiqueta de las pestañas parte de 11 y encoge hasta que quepa «Calendario» (R11)
            val tabStyle = LocalTextStyle.current.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold)  // fuera de la escala
            val room = LocalConfiguration.current.screenWidthDp.dp / TABS.size - 8.dp
            val widest = TABS.maxOf { width(it.first, tabStyle) }
            val tabSize = if (widest > room) 11.sp * (room / widest) else 11.sp  // fuera de la escala
            if (!fullScreen) NavigationBar(containerColor = Palette.surface) {
                TABS.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = nav.tab.ordinal == i, onClick = { nav.select(Tab.entries[i]) },
                        icon = { Icon(painterResource(icon), contentDescription = null) },
                        label = { Text(label, fontWeight = FontWeight.Bold, fontSize = tabSize, maxLines = 1, softWrap = false) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Palette.chip,
                            selectedTextColor = Palette.ok, selectedIconColor = Palette.ok,
                            unselectedTextColor = Palette.muted, unselectedIconColor = Palette.muted))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(refreshing, onRefresh = {
            scope.launch { refreshing = true; try { refreshAll() } finally { refreshing = false } }
        }, Modifier.padding(padding)) {
            // En tableta o en horizontal, una columna centrada de 640 dp: a todo lo ancho, botones y barras medían un palmo
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                if (onboarding || changingGoal) {
                    Onboarding(app, act, leave = if (onboarding) null else ({ changingGoal = false }))
                } else if (strengthDate != null) {
                    StrengthSession(app, strengthDate!!, version, act) { act.run { app.closeStrength() }; strengthDate = null }
                } else if (editingRoutine != null) {
                    RoutineEditor(app, act, editingRoutine!!) { editingRoutine = null }
                } else tabs.SaveableStateProvider(nav.tab.name) {
                    when (nav.tab) {
                        Tab.HOY -> TodayTab(app, version, act, nav) { changingGoal = true }
                        Tab.CALENDARIO -> CalendarTab(app, version, act, nav)
                        Tab.ENTRENAR -> TrainTab(app, version, act, nav)
                        Tab.PROGRESO -> ProgressTab(app, version, act, nav)
                        Tab.PERFIL -> ProfileTab(app, version, act, nav) { changingGoal = true }
                    }
                }
            } }
        }
    } }
}

