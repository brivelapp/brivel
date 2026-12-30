@file:OptIn(kotlin.time.ExperimentalTime::class)  // Clock e Instant de kotlin.time (espera tras un 429)

package app.brivel.app

// Controlador común de las dos apps: guarda en el móvil, sincroniza con intervals.icu y expone cada apartado.

import app.brivel.engine.Profile
import app.brivel.engine.WorkoutEvent
import app.brivel.engine.plusDays
import app.brivel.engine.strengthEvent
import app.brivel.engine.workoutEvent
import app.brivel.intervals.INTERVALS_CLIENT_ID
import app.brivel.intervals.INTERVALS_SCOPES
import app.brivel.intervals.IntervalsClient
import app.brivel.intervals.IntervalsException
import app.brivel.intervals.exchangeIntervalsCode
import app.brivel.intervals.str
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import app.brivel.sync.SYNC_BAD_CODE
import app.brivel.sync.SyncClient
import app.brivel.sync.SyncCode
import app.brivel.sync.Syncer
import app.brivel.sync.deriveKeys
import app.brivel.sync.joining
import app.brivel.sync.merge
import io.ktor.client.engine.HttpClientEngine
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json

private const val DATA_KEY = "brivel.data"
internal const val RESCUE_KEY = "brivel.data.rescate"  // lo guardado que no se pudo leer entero, tal cual (Rescue.kt)
private const val WIDGETS_KEY = "brivel.widgets.today"  // los widgets de Hoy de este dispositivo (Widgets.kt)
private const val TILES_KEY = "brivel.tiles.progress"  // los cuatro de arriba en Progreso, de este dispositivo
private const val API_KEY = "intervals.apiKey"  // cuentas vinculadas con clave antes de OAuth (2026-11-07)
private const val INTERVALS_TOKEN = "intervals.token"  // token de OAuth, en el almacén seguro
private const val INTERVALS_PKCE = "intervals.pkce"  // "state verificador" mientras se conecta
internal const val SYNC_STATE_KEY = "brivel.sync"  // sync/Syncer.kt
private const val SYNC_CODE_KEY = "sync.code"  // en el almacén seguro, como la clave de intervals.icu
private const val SYNC_CONSENT_KEY = "brivel.syncConsent"  // fecha y versión de la política aceptadas (CUMPLIMIENTO #6)
private const val SYNC_URL = "https://brivel.app/api/boveda"
private const val GARMIN_URL = "https://brivel.app/api/garmin"
private const val GARMIN_KEY = "garmin.key"  // en el almacén seguro mientras se conecta; después, en AppData.garminLink
private const val GARMIN_PUB = "garmin.pub"
private const val GARMIN_STATE = "garmin.state"
private const val WATCH_SENT_KEY = "garmin.sent"  // lo mandado hoy a Garmin desde este dispositivo: fecha|deporte,deporte
private const val GARMIN_CONSENT_KEY = "brivel.garminConsent"  // fecha y versión de la política aceptadas (CUMPLIMIENTO #6)
private const val CONNECT_CLOSED_KEY = "brivel.connect.closed"  // «¿Tienes reloj?» cerrada en este dispositivo (decisión 7)
private const val WATCH_DESTINATION_KEY = "brivel.watch.destination"  // el último destino de «Enviar al reloj» en las apps (R3a P7)
private const val REST_KEY = "brivel.rest"  // el descanso entre series en marcha en este dispositivo (Rest.kt)
private const val ROUTINE_DRAFTS_KEY = "brivel.routine.drafts"  // los borradores del editor de rutina en este dispositivo
// Lo de este dispositivo que una acción reversible puede cambiar, y que «Deshacer» devuelve: los widgets y el descanso
private const val TRAINING_KEY = "brivel.training"  // el entreno de fuerza en marcha en este dispositivo (StrengthFlow.kt)
private val UNDO_KEYS = listOf(WIDGETS_KEY, REST_KEY, TRAINING_KEY)
// Todo lo que se guarda, para «Borrar mis datos»: una clave nueva va aquí o DataSafetyTest falla
private val STORE_KEYS = listOf(DATA_KEY, RESCUE_KEY, WIDGETS_KEY, TILES_KEY, SYNC_STATE_KEY, SYNC_CONSENT_KEY, WATCH_SENT_KEY,
    GARMIN_CONSENT_KEY, CONNECT_CLOSED_KEY, WATCH_DESTINATION_KEY, REST_KEY, ROUTINE_DRAFTS_KEY, TRAINING_KEY)
private val SECRET_KEYS = listOf(API_KEY, INTERVALS_TOKEN, INTERVALS_PKCE, SYNC_CODE_KEY, GARMIN_KEY, GARMIN_PUB, GARMIN_STATE)

/**
 * store: datos de la app; secrets: almacén seguro del sistema (solo la clave de intervals.icu).
 * today: la fecha de hoy (inyectable para los tests); httpEngine: solo para tests.
 */
class BrivelApp(
    private val store: KeyValueStore,
    private val secrets: KeyValueStore,
    private val today: () -> LocalDate,
    private val httpEngine: HttpClientEngine? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // shortcut: claves del nombre anterior, que la web de brivel.app usó hasta el 2026-11-02; quitar cuando nadie las tenga
    init {
        for ((old, new) in listOf("trainsync.data" to DATA_KEY, "trainsync.sync" to SYNC_STATE_KEY, "trainsync.syncConsent" to SYNC_CONSENT_KEY)) {
            val value = store.read(old) ?: continue
            if (store.read(new) == null) store.write(new, value)
            store.write(old, null)
        }
    }

    var data: AppData = store.read(DATA_KEY)?.let(::open) ?: AppData()
        private set

    /** Lo guardado. Si algo no se puede leer, se aparta tal cual y la próxima sincronización junta sin borrar nada. */
    private fun open(raw: String): AppData {
        val loaded = loadData(raw, json)
        if (loaded.damaged) {
            store.write(DATA_KEY, null)  // antes de la copia: en el navegador, las dos juntas podrían no caber
            store.write(RESCUE_KEY, raw)
            // Lo recuperado, ya como lo guardado; si no cupiera, sigue en memoria y se guarda con el primer cambio
            runCatching { store.write(DATA_KEY, json.encodeToString(loaded.data)) }
            // Sin la base, lo que falta aquí no cuenta como borrado: vuelve del servidor en vez de borrarse en él
            store.write(SYNC_STATE_KEY, null)
        }
        return loaded.data
    }

    /** Vuelve a leer lo guardado: en la web, otra pestaña lo ha cambiado. Lo que se podía deshacer era de antes. */
    fun reload() {
        data = store.read(DATA_KEY)?.let(::open) ?: AppData()
        lastUndo = null
    }

    /** El aviso de que hay datos apartados sin leer, con la copia (`rescueJson`) para guardarla; null si todo se leyó. */
    val rescueText: String? get() = RESCUE_TEXT.takeIf { store.read(RESCUE_KEY) != null }

    /** Lo apartado, tal como estaba guardado. */
    fun rescueJson(): String? = store.read(RESCUE_KEY)

    fun rescueFileName(): String = "brivel-sin-leer-${today()}.json"

    /** «Descartar»: ya tiene su copia, o no la quiere. */
    fun forgetRescue() = store.write(RESCUE_KEY, null)

    /** Guarda, y antes apunta lo que sale de los datos nuevos: los kilómetros del material y las medallas ganadas. */
    private fun save(new: AppData, derive: Boolean = true) {
        data = if (derive) derived(new) else new
        store.write(DATA_KEY, json.encodeToString(data))
    }

    // Si el cálculo fallara con unos datos raros, se guarda igual: lo apuntado por el usuario no se pierde
    private fun derived(new: AppData): AppData = runCatching { awardBadges(countGear(new, today()), today()) }.getOrDefault(new)

    // Al abrir: lo que una versión anterior no apuntó (medallas ya ganadas, kilómetros del material)
    init { derived(data).let { if (it !== data) save(it) } }

    // ------------------------------------------------------------ lo ya calculado (UX-R10W-001)

    // Las tres apps vuelven a pedir su pantalla en cada pintado y, con un año de datos, calcularla cuesta cientos de ms.
    // Se guarda hasta que cambian los datos (cada save deja otro AppData) o el día. Desde el hilo principal, como el resto.
    private val memo = HashMap<List<Any?>, Any?>()
    private var memoData: AppData? = null
    private var memoDay: LocalDate? = null

    /** Lo que da `compute` con los datos y el día de ahora, calculado una sola vez; `key`: la llamada y sus argumentos. */
    internal fun <T> cached(vararg key: Any?, compute: () -> T): T {
        val day = today()
        if (memoData !== data || memoDay != day) {
            memo.clear()
            memoData = data
            memoDay = day
        }
        val k = key.toList()
        @Suppress("UNCHECKED_CAST")
        return if (k in memo) memo[k] as T else compute().also { memo[k] = it }
    }

    /** Los planes de semana que no dependen de lo hecho sobreviven a los cambios de datos (mover una sesión, marcar hecha). */
    private val planMemo = HashMap<Any, Any>()

    private fun planner(): Planner = cached("planner") {
        planMemo.takeIf { it.size > 400 }?.clear()
        Planner(data, today(), planMemo)
    }

    // ------------------------------------------------------------ deshacer (UX T2; decisión 1 del director, R4 P-02)

    /** La última acción que se puede deshacer: su aviso, los datos de antes y de después, y lo de UNDO_KEYS antes y después. */
    private class Undo(val text: String, val before: AppData, val after: AppData, val keys: List<String>, val deviceBefore: List<String?>, val deviceAfter: List<String?>)
    private var lastUndo: Undo? = null

    /** El aviso de la última acción que se puede deshacer («Fuerza: hecha»), o null si no hay ninguna. */
    val undoText: String? get() = lastUndo?.text

    /**
     * Cada app lo llama antes de una acción del usuario: si después hay `undoText`, es de esa acción y su aviso lleva
     * «Deshacer». Qué acciones se pueden deshacer lo decide el núcleo (las que llevan `undoable`), no cada pantalla.
     */
    fun forgetUndo() { lastUndo = null }

    /**
     * Deshace la última acción reversible y devuelve el aviso. Solo vuelve atrás lo que cambió esa acción: lo que llegó
     * después (otro dispositivo, Garmin, intervals.icu) se queda, combinado a tres bandas como al sincronizar
     * (sync/Merge.kt). La próxima sincronización sube lo deshecho como cualquier otro cambio.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun undo(): String {
        val u = checkNotNull(lastUndo) { "Ya no hay nada que deshacer" }
        lastUndo = null
        if (u.before !== u.after) {
            val back = merge(base = u.after, local = u.before, remote = data).data
            // Ninguna acción reversible toca la copia de intervals.icu; una medalla que ganó la acción se va con ella
            save(back.copy(cache = data.cache, badges = back.badges.filterKeys { it in u.before.badges || it !in u.after.badges }))
        }
        // Lo de este dispositivo vuelve si nada lo ha cambiado después (otro descanso, otro orden de widgets)
        u.keys.forEachIndexed { i, key -> if (store.read(key) == u.deviceAfter[i]) store.write(key, u.deviceBefore[i]) }
        return UNDONE_TEXT
    }

    /** Hace `action` y la deja lista para deshacer, con el aviso que da `text` ya hecha (puede contar lo que cambió). */
    private inline fun <T> undoable(text: () -> String, extraKeys: List<String> = emptyList(), action: () -> T): T {
        val before = data
        val keys = UNDO_KEYS + extraKeys
        val device = keys.map(store::read)
        return action().also { lastUndo = Undo(text(), before, data, keys, device, keys.map(store::read)) }
    }

    /** Los datos combinados con los de otro dispositivo (sync/Syncer.kt). */
    internal fun replaceData(new: AppData) = save(new)

    // ------------------------------------------------------------ objetivo y perfil

    /** Primera vez: falta el perfil o el objetivo. */
    val needsOnboarding: Boolean get() = data.profile == null || data.goal == null

    fun saveProfile(profile: UserProfile) = save(data.copy(profile = profile))

    /**
     * El perfil tiene lo que pide un plan (algún día con minutos). Sin él, al elegir un objetivo con plan la bienvenida
     * pregunta deportes, semana, fuerza y nivel; con él, solo el objetivo.
     */
    val hasPlanProfile: Boolean get() = data.profile?.days?.values?.any { it > 0 } == true

    /**
     * «Ya tengo mi rutina»: sin plan. Sin perfil de antes, solo el año y los días vacíos, para que si un día pide un plan
     * la bienvenida le pregunte lo demás.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun startWithoutPlan(birthYear: Int?) {
        val profile = data.profile ?: UserProfile(days = emptyMap())
        save(data.copy(profile = profile.copy(birthYear = birthYear ?: profile.birthYear)))
        setGoal(GoalKind.OWN)
    }

    /** Nuevo objetivo: los planes sin fecha empiezan un bloque nuevo este lunes. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun setGoal(kind: GoalKind, race: RaceInfo? = null) {
        require(kind != GoalKind.RACE || race != null) { "Una carrera necesita nombre, deporte y fecha" }
        val now = today()
        save(data.copy(goal = UserGoal(kind, race, now.toString()), blockStart = mondayOf(now).toString()))
    }

    /** Otra carrera antes de la principal (preparatoria, B o C): el plan afina unos días antes y recupera después. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun addRace(race: RaceInfo) {
        val goal = data.goal
        val main = goal?.race?.takeIf { goal.kind == GoalKind.RACE }
        require(goal != null && main != null) { "Primero elige una carrera principal como objetivo" }
        val date = LocalDate.parse(race.date)
        require(race.name.isNotBlank()) { "Ponle un nombre a la carrera" }
        require(date >= today() && date < LocalDate.parse(main.date)) { "Tiene que ser antes de ${main.name} y no en el pasado" }
        require(race.priority in setOf("B", "C")) { "Una carrera preparatoria es importante (B) o de preparación (C)" }
        save(data.copy(goal = goal.copy(otherRaces = (goal.otherRaces.filterNot { it.date == race.date } + race).sortedBy { it.date })))
    }

    fun removeRace(date: String) {
        val goal = data.goal ?: return
        save(data.copy(goal = goal.copy(otherRaces = goal.otherRaces.filterNot { it.date == date })))
    }

    /** Abandonar el objetivo: la app vuelve a preguntar qué quieres. */
    fun abandonGoal() = save(data.copy(goal = null))

    // ------------------------------------------------------------ apartados

    fun todayScreen(): TodayScreen = cached("today") { buildToday(data, today(), planner()) }

    // ------------------------------------------------------------ widgets de Hoy (Widgets.kt)

    /** Los de este dispositivo: se guardan aparte y no se sincronizan, porque cada pantalla tiene su sitio. */
    val widgetSlots: List<WidgetSlot>
        get() = store.read(WIDGETS_KEY)?.let { runCatching { json.decodeFromString<List<WidgetSlot>>(it) }.getOrNull() }
            ?.let(::cleanSlots) ?: DEFAULT_WIDGETS

    private fun saveWidgets(slots: List<WidgetSlot>) = store.write(WIDGETS_KEY, json.encodeToString(slots))

    /**
     * La dirección de la conexión que trae los datos del reloj en esta plataforma: la de los widgets sin datos y la de
     * «¿Tienes reloj?» (R3a P2 y P7). Las apps, Health Connect o Apple Salud; la web la cambia a Garmin.
     */
    var connectRoute: String = CONNECT_ROUTE

    /** Lo que dice un widget del reloj sin datos: lo que esa plataforma puede conectar (Texts.kt, R8 §P8). */
    var connectEmpty: String = CONNECT_EMPTY_ANDROID

    fun todayWidgets(): List<WidgetView> = widgetSlots.let { slots -> cached("widgets", slots) { widgetViews(slots, data, today(), ::progress, connectRoute, connectEmpty) } }
    fun widgetChoices(): List<WidgetChoice> = WIDGETS.map { (key, title, text) -> WidgetChoice(key, title, text, widgetSlots.any { it.key == key }) }

    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun addWidget(key: String, wide: Boolean) = saveWidgets(addSlot(widgetSlots, key, wide))
    fun removeWidget(key: String) = undoable({ "${WIDGETS.firstOrNull { it.first == key }?.second ?: key}: quitado de Hoy" }) {
        saveWidgets(widgetSlots.filterNot { it.key == key })
    }
    fun setWidgetWide(key: String, wide: Boolean) = saveWidgets(widgetSlots.map { if (it.key == key) it.copy(wide = wide) else it })
    /** Lo pone en la posición `to` (0 es el primero, justo debajo de la sesión de hoy). */
    fun moveWidget(key: String, to: Int) = saveWidgets(moveSlot(widgetSlots, key, to))

    /** Lo que se anuncia tras poner `key` en la posición `to` de la lista (sin moverlo): «Sueño, ahora 2.º de 4». */
    fun widgetPositionAnnouncement(key: String, to: Int): String = widgetSlots.let { slots ->
        widgetPositionText(TITLES[key] ?: key, slotIndexAfterMove(slots, key, to).coerceAtLeast(0), slots.size)
    }

    /** Lo que se anuncia al coger `key` con el teclado. */
    fun widgetPickedAnnouncement(key: String): String = widgetSlots.let { slots ->
        widgetPickedText(TITLES[key] ?: key, slots.indexOfFirst { it.key == key }.coerceAtLeast(0), slots.size)
    }

    /** Los cuatro de arriba en Progreso, de este dispositivo como los de Hoy. */
    val progressTileKeys: List<String>
        get() = store.read(TILES_KEY)?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
            ?.let(::cleanTiles) ?: DEFAULT_TILES

    fun progressTiles(): List<WidgetView> = progressTileKeys.let { keys -> cached("tiles", keys) { tileViews(keys, data, today(), ::progress, connectRoute, connectEmpty) } }
    fun tileChoices(): List<WidgetChoice> = PROGRESS_TILES.map { (key, title, text) -> WidgetChoice(key, title, text, key in progressTileKeys) }

    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun setProgressTiles(keys: List<String>) {
        require(keys.distinct().size == TILE_COUNT && keys.all { k -> PROGRESS_TILES.any { it.first == k } }) { "Elige $TILE_COUNT" }
        store.write(TILES_KEY, json.encodeToString(keys))
    }
    fun month(year: Int, month: Int): MonthScreen = cached("month", year, month) { buildMonth(data, today(), year, month, planner()) }
    fun progress(): ProgressScreen = cached("progress") { buildProgress(data, today()) }
    /** El plan entero, semana a semana (PlanOverview.kt); null sin objetivo. Solo para su pantalla: cuesta semanas de plan. */
    fun planOverview(): PlanOverview? = cached("plan") { buildPlanOverview(data, today(), planner()) }
    /**
     * La línea de «El plan entero» en el Calendario sin calcular el plan entero (R3a P8 A, crítica de R10a): el mismo
     * texto que `planOverview()?.subtitle`; null sin plan.
     */
    fun planSubtitle(): String? = cached("planSubtitle") { planSubtitleOf(data, today(), planner()) }
    /** La semana de ese día, para enseñarla debajo del mes (CalendarWeek.kt). */
    @Throws(Exception::class)
    fun calendarWeek(date: String): CalendarWeek = cached("calendarWeek", mondayOf(LocalDate.parse(date))) { buildCalendarWeek(data, today(), LocalDate.parse(date), planner()) }
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun day(date: String): DayView = cached("day", date) { planner().day(LocalDate.parse(date)) }

    // ------------------------------------------------------------ acciones del día

    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun markDone(date: String, sport: String) = undoable({ "${sportName(sport)}: hecha" }) {
        require(date <= today().toString()) { "No se puede marcar como hecha una sesión futura" }
        if (data.manualDone.none { it.date == date && it.sport == sport }) {
            save(data.copy(manualDone = data.manualDone + ManualDone(date, sport)))
        }
    }

    /** «No la hice»: el camino sin prisa para quitar «La he hecho» (R4 P-02), que el aviso permite deshacer otra vez. */
    fun unmarkDone(date: String, sport: String) = undoable({ "${sportName(sport)}: pendiente" }) {
        save(data.copy(manualDone = data.manualDone.filterNot { it.date == date && it.sport == sport }))
    }

    /** Si se marcó a mano con «La he hecho» (y no por una actividad): solo así se puede quitar con «No la hice». */
    fun isMarkedDone(date: String, sport: String): Boolean = data.manualDone.any { it.date == date && it.sport == sport }

    /** La alternativa elegida pasa a ser la sesión del día (en la app y, al enviarla, en el reloj). */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun chooseAlternative(date: String, plannedSport: String, chosenSport: String) {
        val day = (data.choices[date] ?: emptyMap()) + (plannedSport to chosenSport)
        save(data.copy(choices = data.choices + (date to day)))
    }

    fun clearChoice(date: String) = save(data.copy(choices = data.choices - date))

    /**
     * La hoja «Mover» (R3a P4, decisión 10 del director): cada día que queda de la semana con lo que pasaría, también los
     * ocupados (intercambiar) y los que no se pueden elegir, con su motivo. Fuera de la semana, una fila que lo explica.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun moveSheet(date: String, slot: String): MoveSheet {
        val week = planner().week(mondayOf(LocalDate.parse(date))).days
        val item = week.first { it.date == date }.items.firstOrNull { it.slot == slot }
        requireNotNull(item) { "Ese día ya no tiene esa sesión" }
        return buildMoveSheet(item, week, date, today())
    }

    /** Días a los que se puede mover (o intercambiar) la sesión `slot` de `date`: los de la hoja con acción. */
    fun moveTargets(date: String, slot: String): List<String> {
        if (LocalDate.parse(date) < today()) return emptyList()
        return planner().day(LocalDate.parse(date)).items.firstOrNull { it.slot == slot }?.let {
            moveSheet(date, slot).days.filter { d -> d.action != null }.map { d -> d.date }
        } ?: emptyList()
    }

    /**
     * Mueve la sesión a otro día de su semana; moverla al día del plan la devuelve a su sitio. Si ese día ya tiene una del
     * mismo hueco, las intercambia: la otra pasa a `date` (R3a P4). Las dos cosas se deshacen con «Deshacer».
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun moveSession(date: String, slot: String, to: String) {
        require(to in moveTargets(date, slot)) { "Solo se puede mover a un día que queda de esa semana" }
        val item = day(date).items.first { it.slot == slot }
        val other = day(to).items.firstOrNull { it.slot == slot }
        val origin = item.movedFrom ?: date
        val otherOrigin = other?.let { it.movedFrom ?: to }
        val text = if (other != null) swapText(item.sport, to) else moveText(item.sport, to, back = to == origin)
        undoable({ text }) {
            // Cada sesión se apunta desde el día del plan: volver a él quita el cambio (Planner.moveSessions)
            fun MutableList<SessionMove>.put(from: String, at: String) {
                removeAll { it.from == from && it.slot == slot }
                if (at != from) add(SessionMove(from, slot, at))
            }
            val moves = data.moves.toMutableList()
            moves.put(origin, to)
            if (otherOrigin != null) moves.put(otherOrigin, date)
            save(data.copy(moves = moves), derive = false)  // mover no cambia medallas ni material: no se recalculan
        }
    }

    // ------------------------------------------------------------ rutinas propias (Routines.kt)

    val routines: List<Routine> get() = data.routines

    /**
     * Crea (id vacío) o cambia una rutina; los días que se le asignan dejan de ser de las demás. Cuenta desde hoy.
     * shortcut: quitar un día a otra rutina, o borrarla, también cambia sus días ya pasados en el calendario; guardar
     * el historial de asignaciones si alguien lo echa en falta.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveRoutine(routine: Routine): Routine {
        val r = validRoutine(routine, data.customExercises).copy(id = routine.id.ifBlank { kotlin.random.Random.nextLong().toULong().toString(36) },
            since = today().toString())
        val others = data.routines.filter { it.id != r.id }.map { it.copy(days = it.days - r.days.toSet()) }
        save(data.copy(routines = others + r))
        discardRoutineDraft(routine.id)
        return r
    }

    fun deleteRoutine(id: String) {
        save(data.copy(routines = data.routines.filter { it.id != id }))
        discardRoutineDraft(id)
    }

    /**
     * Lo que pasará al guardar con esos días (UX-R03b-006): «El martes era de «Pierna»: al guardar, pasa a «Torso».», una
     * frase por día que hoy es de otra rutina, en el orden de la semana.
     */
    fun routineDayNotes(draft: Routine): List<String> = WEEKDAY_LABEL.keys.filter { it in draft.days }.mapNotNull { d ->
        data.routines.firstOrNull { it.id != draft.id && d in it.days }?.let { routineDayNote(d, it.name, draft.name) }
    }

    // ------------------------------------------------------------ borradores del editor de rutina (decisión 6 del director)

    // Lo escrito en el editor se guarda a cada cambio, por id de rutina ("" la nueva): cerrar, recargar o cerrar la app no
    // lo pierde (UX-R02-008, UX-R10a-005, UX-R10i-001). Es de este dispositivo, como los widgets: no se sincroniza
    private fun routineDrafts(): Map<String, Routine> =
        store.read(ROUTINE_DRAFTS_KEY)?.let { runCatching { json.decodeFromString<Map<String, Routine>>(it) }.getOrNull() } ?: emptyMap()

    private fun saveRoutineDrafts(all: Map<String, Routine>) = store.write(ROUTINE_DRAFTS_KEY, all.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) })

    /** Con lo que empieza el editor de esa rutina ("" la nueva): su borrador si lo hay; si no, la rutina guardada o una vacía. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun routineToEdit(id: String): Routine = routineDrafts()[id] ?: if (id.isEmpty()) NEW_ROUTINE
        else data.routines.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Esa rutina ya no existe")

    /** Las rutinas con cambios sin guardar en este dispositivo: Rutinas enseña una fila «Borrador sin guardar» por cada una. */
    val routineDraftList: List<Routine> get() = routineDrafts().values.toList()

    /** Guarda lo escrito en el editor; si queda igual que lo guardado (o que una rutina nueva vacía), ya no es borrador. */
    fun saveRoutineDraft(draft: Routine) {
        val saved = if (draft.id.isEmpty()) NEW_ROUTINE else data.routines.firstOrNull { it.id == draft.id }
        saveRoutineDrafts(if (draft == saved) routineDrafts() - draft.id else routineDrafts() + (draft.id to draft))
    }

    /** «Cancelar» → «¿Descartar los cambios?» → «Descartar». */
    fun discardRoutineDraft(id: String) = saveRoutineDrafts(routineDrafts() - id)

    // ------------------------------------------------------------ entreno libre (Planner.applyWorkouts)

    /** El entreno libre de hoy, o null si no se ha empezado ninguno. */
    val workoutToday: FreeWorkout? get() = today().toString().let { d -> data.workouts.firstOrNull { it.date == d } }

    /**
     * Empieza hoy un entreno libre: vacío (`routineId` null) o con los ejercicios de una rutina, aunque hoy no le toque.
     * Hoy sustituye a la fuerza del plan. Si ya había uno empezado, devuelve ese sin cambiarlo.
     * shortcut: solo hoy; apuntar un entreno libre de un día pasado, cuando alguien lo pida.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun startWorkout(routineId: String?): FreeWorkout {
        workoutToday?.let { return it }
        val routine = routineId?.let { id ->
            data.routines.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Esa rutina ya no existe")
        }
        val w = FreeWorkout(today().toString(), routine?.name ?: NO_ROUTINE_NAME, routine?.exercises ?: emptyList(), routine?.rir ?: 2)
        save(data.copy(workouts = data.workouts + w))
        return w
    }

    /**
     * La píldora de fuerza de Entrenar (R3b C1 con los nombres de la decisión 3 de Gabriel, 2026-12-09): con la fuerza de
     * hoy, del plan o de una rutina, sin empezar, «Empezar la fuerza de hoy», y las apps ponen «Entrenar sin rutina» debajo;
     * empezada (o con una sin rutina), «Seguir con la fuerza»; sin fuerza hoy, o ya hecha, «Entrenar sin rutina».
     */
    val trainStrengthAction: String get() {
        val date = today().toString()
        val day = day(date)
        return when {
            workoutToday != null -> TODAY_STRENGTH_GO_ON
            day.items.none { it.isStrength } || "strength" in day.doneSports -> NO_ROUTINE_ACTION
            data.sets.any { it.date == date } -> TODAY_STRENGTH_GO_ON
            else -> TODAY_STRENGTH_START
        }
    }

    /** Lo que abre la píldora: la fuerza de hoy o, si dice «Entrenar sin rutina», una nueva. Devuelve su fecha. */
    @Throws(Exception::class)
    fun openTrainStrength(): String =
        if (trainStrengthAction == NO_ROUTINE_ACTION) startWorkout(null).date else today().toString()

    /**
     * Bajo la píldora, si empezar una sin rutina quitaría de hoy la fuerza del plan o de una rutina (UX-R03b-001): vuelve
     * al descartarla (`discardWorkout`). null si no quita nada o si ya se ha empezado alguna.
     */
    val noRoutineNote: String? get() = NO_ROUTINE_REPLACES.takeIf {
        trainStrengthAction != TODAY_STRENGTH_GO_ON && day(today().toString()).items.any { it.isStrength }
    }

    private fun changeWorkout(change: (FreeWorkout) -> FreeWorkout) {
        val w = workoutToday ?: throw IllegalStateException("No tienes ningún entreno de fuerza empezado hoy.")
        save(data.copy(workouts = data.workouts.filter { it.date != w.date } + change(w)))
    }

    private fun FreeWorkout.with(name: String, change: (RoutineExercise) -> RoutineExercise): FreeWorkout {
        requireInternal(exercises.any { it.name == name }) { "Ese ejercicio no está en el entreno" }
        return copy(exercises = exercises.map { if (it.name == name) change(it) else it })
    }

    /** Añade un ejercicio al entreno libre de hoy: 3 series de 8–12 repeticiones, o de 20–40 segundos si va por tiempo. */
    @Throws(Exception::class)
    fun addWorkoutExercise(name: String) {
        val info = exerciseInfo(name, data.customExercises) ?: throw IllegalArgumentException("«$name» no está en la biblioteca")
        changeWorkout { w ->
            require(w.exercises.none { it.name == name }) { "Ese ejercicio ya está en el entreno" }
            require(w.exercises.size < 30) { "Un entreno tiene 30 ejercicios como mucho" }
            w.copy(exercises = w.exercises + if (info.timed) RoutineExercise(name, 3, 20, 40) else RoutineExercise(name, 3, 8, 12))
        }
    }

    /**
     * Quita un ejercicio del entreno libre de hoy, con las series que tuviera apuntadas hoy. Sin series se puede deshacer;
     * con series no, y cada app pregunta antes: pasado el aviso no habría forma de recuperarlas (R12 sobre R4 P-02).
     */
    @Throws(Exception::class)
    fun removeWorkoutExercise(name: String) {
        val date = today().toString()
        val remove = {
            changeWorkout { w -> w.with(name) { it }.copy(exercises = w.exercises.filter { it.name != name }) }
            save(data.copy(sets = data.sets.filterNot { it.date == date && it.exercise == name }))
        }
        if (data.sets.any { it.date == date && it.exercise == name }) remove() else undoable({ "$name: quitado del entreno" }, action = remove)
    }

    /** Una serie más (`delta` 1) o una menos (−1) en un ejercicio del entreno libre de hoy; entre 1 y 10. */
    @Throws(Exception::class)
    fun changeWorkoutSets(name: String, delta: Int) = changeWorkout { w ->
        w.with(name) { e ->
            require(e.sets + delta in 1..10) { "Entre 1 y 10 series" }
            e.copy(sets = e.sets + delta)
        }
    }

    /** Pone o quita la superserie de un ejercicio del entreno libre de hoy con el anterior. */
    @Throws(Exception::class)
    fun linkWorkoutExercise(name: String, linked: Boolean) = changeWorkout { w ->
        require(!linked || w.exercises.firstOrNull()?.name != name) { "El primer ejercicio no tiene uno anterior" }
        w.with(name) { it.copy(linked = linked) }
    }

    /** Descarta el entreno libre de hoy y las series apuntadas hoy en sus ejercicios: el día vuelve a su plan. */
    /** Al salir de la sesión de fuerza: un entreno libre sin ejercicios se descarta, así abrirlo sin querer no quita la fuerza del plan. */
    fun closeStrength() {
        pauseTraining()
        if (workoutToday?.exercises?.isEmpty() == true) discardWorkout()
    }

    fun discardWorkout() {
        val w = workoutToday ?: return
        val names = w.exercises.map { it.name }.toSet()
        save(data.copy(workouts = data.workouts.filter { it.date != w.date },
            sets = data.sets.filterNot { it.date == w.date && it.exercise in names }))
        if (storedRest()?.date == w.date) saveRest(null)
    }

    // ------------------------------------------------------------ sesiones propias de resistencia (OwnSessions.kt)

    val ownSessions: List<OwnSession> get() = data.ownSessions

    /**
     * Crea (id vacío) o cambia una sesión propia. Los días de la semana que se le asignan dejan de ser de las demás de su
     * deporte. Cuenta desde hoy: lo pasado no cambia.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveOwnSession(session: OwnSession): OwnSession {
        val old = data.ownSessions.firstOrNull { it.id == session.id }
        val s = validOwnSession(session).copy(id = session.id.ifBlank { kotlin.random.Random.nextLong().toULong().toString(36) },
            since = today().toString(), dates = old?.dates ?: emptyList())
        val others = data.ownSessions.filter { it.id != s.id }.map { if (it.sport == s.sport) it.copy(days = it.days - s.days.toSet()) else it }
        save(data.copy(ownSessions = others + s))
        return s
    }

    fun deleteOwnSession(id: String) = save(data.copy(ownSessions = data.ownSessions.filter { it.id != id }))

    /** Pone una sesión propia un día concreto, de hoy en adelante: ese día sustituye a la de su deporte. */
    @Throws(Exception::class)
    fun scheduleOwnSession(id: String, date: String) {
        val s = data.ownSessions.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Esa sesión ya no existe")
        require(LocalDate.parse(date) >= today()) { "Solo se puede poner de hoy en adelante" }
        // Ese día, las demás de su deporte puestas a mano le dejan el sitio
        save(data.copy(ownSessions = data.ownSessions.map {
            when {
                it.id == id -> it.copy(dates = (it.dates + date).distinct().sorted())
                it.sport == s.sport -> it.copy(dates = it.dates - date)
                else -> it
            }
        }))
    }

    /** Pone una sesión propia hoy. */
    @Throws(Exception::class)
    fun doOwnSessionToday(id: String) = scheduleOwnSession(id, today().toString())

    /** Quita una sesión propia de un día concreto en el que se puso a mano: ese día vuelve a su plan. */
    fun unscheduleOwnSession(id: String, date: String) =
        save(data.copy(ownSessions = data.ownSessions.map { if (it.id == id) it.copy(dates = it.dates - date) else it }))

    // ------------------------------------------------------------ biblioteca y ejercicios propios (Library.kt)

    val customExercises: List<CustomExercise> get() = data.customExercises

    /** El material que tiene el usuario (vacío: sin indicar). Filtra la rotación de ejercicios y «solo con mi material». */
    val equipment: List<String> get() = data.equipment

    @Throws(Exception::class)
    fun setEquipment(tags: List<String>) {
        requireInternal(tags.all { it in EQUIPMENT }) { "Material no válido" }
        save(data.copy(equipment = EQUIPMENT.filter { it in tags }))
    }

    /** La biblioteca por zona del cuerpo; `mine`: solo lo que se puede hacer con el material del usuario. */
    fun libraryByZone(query: String, zone: String?, equipment: String?, mine: Boolean): List<ExerciseCard> =
        library(query, null, equipment, data.customExercises, zone, data.equipment.takeIf { mine && it.isNotEmpty() })

    fun library(query: String, pattern: String?, equipment: String?): List<ExerciseCard> =
        library(query, pattern, equipment, data.customExercises)

    fun exerciseCard(name: String): ExerciseCard? = exerciseCard(name, data.customExercises)

    /** La figura G de un ejercicio de la biblioteca o propio (FigureMoves.kt); null si no se conoce. */
    fun exerciseFigure(name: String): FigureView? = exerciseCard(name)?.let { figureView(name, it.pattern, it.equipment) }

    fun swapOptions(name: String): List<ExerciseCard> = swapOptions(name, data.customExercises)

    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveCustomExercise(exercise: CustomExercise): CustomExercise {
        val e = validCustomExercise(exercise, data.customExercises)
        save(data.copy(customExercises = data.customExercises + e))
        return e
    }

    /** Lo ya apuntado se queda en el historial con su nombre; solo se impide si el plan aún lo usa. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun deleteCustomExercise(name: String) {
        data.routines.firstOrNull { r -> r.exercises.any { it.name == name } }?.let {
            throw IllegalArgumentException("Está en la rutina «${it.name}»: quítalo de ahí antes")
        }
        require(data.swaps.none { swapped(it.original, data.swaps, "9999-12-31") == name }) { "Está cambiado por otro en tu plan: deshaz el cambio antes" }
        save(data.copy(customExercises = data.customExercises.filter { it.name != name }))
    }

    /** "Hoy no puedo" (0) o "puedo entrenar este día" (minutos): la semana se recalcula desde hoy. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun changeDay(date: String, minutes: Int) {
        val now = today()
        val target = LocalDate.parse(date)
        val monday = mondayOf(now)
        require(target >= now && target < monday.plusDays(7)) { "Solo se pueden cambiar los días que quedan de esta semana" }
        val key = monday.toString()
        val weekday = Planner.weekdayOf(target)
        val week = planner().week(monday)  // cómo estaba: el aviso dice adónde pasa cada sesión (R3a P6)
        undoable({ dayChangeText(date, minutes, now.toString(), week, planner().week(monday)) }) {
            val current = data.weekChanges[key]
            val changes = (current?.changes ?: emptyMap()) + (weekday to minutes)
            // Un cambio de otro día guarda el anterior: los días que ya pasaron siguen como estaban
            val earlier = current?.let { if (it.since == now.toString()) it.earlier else it.earlier + it.copy(earlier = emptyList()) } ?: emptyList()
            save(data.copy(weekChanges = data.weekChanges + (key to WeekChange(changes, now.toString(), earlier))))
        }
    }

    /** Se puede cambiar lo propuesto (entrenar o no) en los días que quedan de esta semana. */
    fun canChangeDay(date: String): Boolean {
        if (data.goal?.kind == GoalKind.OWN) return false  // sin plan: no hay sesión de Brivel que quitar ni poner
        val now = today()
        val target = LocalDate.parse(date)
        return target >= now && target < mondayOf(now).plusDays(7)
    }

    /** Minutos para un día de descanso que quieres entrenar: lo que te deja el motor o tu día típico. */
    fun minutesToTrain(day: DayView): Int =
        day.availableMin ?: data.profile?.days?.values?.filter { it > 0 }?.sorted()?.let { it[it.size / 2] } ?: 45

    fun resetWeek() = save(data.copy(weekChanges = data.weekChanges - mondayOf(today()).toString()))

    // ------------------------------------------------------------ «¿Tienes reloj?» (decisión 7 del director; R3a P7, R3c P13)

    /**
     * La única invitación a conectar el reloj en Hoy: sale mientras no haya nada conectado (Garmin, intervals.icu ni datos
     * de Health Connect o Apple Salud) y no se haya cerrado en este dispositivo. Cerrada, no vuelve; la línea del detalle
     * de la sesión (CONNECT_LINE) queda como camino fijo. Las apps añaden lo suyo (el Apple Watch, Health Connect).
     */
    val connectInvite: Boolean get() = store.read(CONNECT_CLOSED_KEY) == null && !hasWatchSource

    /** Hay algo conectado que trae datos o recibe la sesión: Garmin, intervals.icu o datos de Health Connect o Apple Salud. */
    val hasWatchSource: Boolean get() = garminConnected || linkedAthlete != null || data.health != null

    /** «Cerrar» en «¿Tienes reloj?»: no vuelve a salir en este dispositivo (no se sincroniza, como los widgets). */
    fun closeConnectInvite() = store.write(CONNECT_CLOSED_KEY, today().toString())

    /**
     * El último destino que eligió en «Enviar al reloj», en este dispositivo (R3a P7, crítica de R10a): con dos destinos
     * (Garmin o intervals.icu y Health Connect o el Apple Watch), el botón de Hoy usa este sin preguntar cada vez; «Cambiar
     * destino», en el detalle, lo cambia. null: aún no ha elegido.
     */
    var watchDestination: String?
        get() = store.read(WATCH_DESTINATION_KEY)
        set(value) = store.write(WATCH_DESTINATION_KEY, value)

    /** Sin reloj: sueño, energía y agujetas de 1 (mal) a 5 (bien) ajustan la sesión de hoy. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun answerReadiness(sleep: Int, energy: Int, soreness: Int) {
        require(listOf(sleep, energy, soreness).all { it in 1..5 })
        save(data.copy(readiness = data.readiness + (today().toString() to Readiness(sleep, energy, soreness))))
    }

    // ------------------------------------------------------------ intervals.icu

    val linkedAthlete: String? get() = data.intervalsAthlete?.takeIf { secrets.read(INTERVALS_TOKEN) != null }

    // Condiciones de la API de intervals.icu desde el 2026-12-31 (aviso del 2026-12-01): solo OAuth, esperar tras un 429
    // y dejar de acceder en cuanto el atleta retira el permiso
    private var intervalsPausedUntil = Instant.DISTANT_PAST

    private fun client(): IntervalsClient? {
        val athlete = data.intervalsAthlete ?: return null
        val token = secrets.read(INTERVALS_TOKEN)
        if (token == null) {
            // Vinculada con clave antes de OAuth (2026-11-07): ya no vale; se borra con su copia y hay que volver a conectar
            if (secrets.read(API_KEY) != null) unlinkIntervals()
            return null
        }
        val left = intervalsPausedUntil - Clock.System.now()
        if (left.isPositive()) throw IllegalStateException(
            "intervals.icu pide esperar un poco. Vuelve a intentarlo dentro de ${left.inWholeMinutes + 1} min; lo de aquí no cambia.")
        return IntervalsClient(athlete, token, httpEngine, oauth = true)
    }

    /** Pone su título a las actividades de las 2 últimas semanas que aún no lo tienen; devuelve las ya renombradas. */
    private suspend fun renameRecent(c: IntervalsClient, activities: List<kotlinx.serialization.json.JsonObject>, now: LocalDate): Set<String> {
        var renamed = data.renamed
        for (a in activities.filter { it["start_date_local"].str().orEmpty() >= now.plusDays(-14).toString() }) {
            val id = a["id"].str() ?: continue
            val title = activityTitle(a) ?: continue
            if (id in renamed || a["name"].str() == title) continue
            // Un nombre que no se pudo poner no para la sincronización, salvo si piden esperar o retiran el permiso
            try { c.renameActivity(id, title); renamed = renamed + id }
            catch (e: IntervalsException) { if (e.status in setOf(401, 403, 429)) throw e }
        }
        return renamed
    }

    /** Lo que exigen sus condiciones ante sus errores: tras un 429, esperar; sin permiso (401, 403), desvincular y borrar la copia. */
    private fun intervalsFailed(e: IntervalsException): Exception = when (e.status) {
        429 -> {
            intervalsPausedUntil = Clock.System.now() + (e.retryAfterSeconds ?: 60).seconds
            IllegalStateException("intervals.icu pide esperar un poco. Vuelve a intentarlo dentro de un rato; lo de aquí no cambia.", e)
        }
        401, 403 -> {
            unlinkIntervals()
            IllegalStateException("intervals.icu ya no da permiso a Brivel: se ha desconectado y se ha borrado su copia. Si quieres seguir, pulsa «Conectar con intervals.icu».", e)
        }
        else -> e
    }

    /**
     * Primer paso de conectar: la dirección de intervals.icu que se abre en el navegador. Al aceptar, intervals.icu vuelve
     * a `redirect` (brivel://intervals en las apps, brivel.app/intervals en la web) y entonces `finishIntervals`.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun startIntervals(redirect: String): String {
        val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val verifier = b64.encode(CryptographyRandom.Default.nextBytes(32))
        val state = b64.encode(CryptographyRandom.Default.nextBytes(16))
        val challenge = b64.encode(CryptographyProvider.Default.get(SHA256).hasher().hash(verifier.encodeToByteArray()))
        secrets.write(INTERVALS_PKCE, "$state $verifier")
        return URLBuilder("https://intervals.icu/oauth/authorize").apply {
            parameters.append("client_id", INTERVALS_CLIENT_ID)
            parameters.append("redirect_uri", redirect)
            parameters.append("scope", INTERVALS_SCOPES)
            parameters.append("state", state)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
        }.buildString()
    }

    /** De vuelta de intervals.icu (la dirección completa, con ?code=…&state=…): canjea el código y descarga los datos. */
    @Throws(Exception::class)
    suspend fun finishIntervals(callback: String) {
        val pkce = secrets.read(INTERVALS_PKCE)?.split(' ')
            ?: throw IllegalStateException(INTERVALS_RESTART)
        secrets.write(INTERVALS_PKCE, null)
        val params = Url(callback).parameters
        if (params["error"] != null) throw IllegalArgumentException("No se ha conectado porque en intervals.icu no se dio permiso a Brivel. Si quieres conectarlo, pulsa «Conectar con intervals.icu» y acepta.")
        // El state que mandamos: sin él, otra web podría colar su propia cuenta de intervals.icu
        require(params["state"] == pkce[0]) { INTERVALS_RESTART }
        val code = params["code"] ?: throw IllegalArgumentException(INTERVALS_RESTART)
        val (token, athlete) = try {
            exchangeIntervalsCode(code, pkce[1], httpEngine)
        } catch (e: IntervalsException) {
            throw IllegalArgumentException(INTERVALS_RESTART, e)
        }
        secrets.write(INTERVALS_TOKEN, token)
        secrets.write(API_KEY, null)
        save(data.copy(intervalsAthlete = athlete))
        sync()
    }

    /** Desvincula; con OAuth, antes retira el permiso en intervals.icu (sin red, se desvincula igual aquí). */
    @Throws(Exception::class)
    suspend fun disconnectIntervals() {
        runCatching { client() }.getOrNull()?.let { c -> runCatching { c.disconnectApp() }; c.close() }
        unlinkIntervals()
    }

    fun unlinkIntervals() {
        secrets.write(API_KEY, null)
        secrets.write(INTERVALS_TOKEN, null)
        save(data.copy(intervalsAthlete = null, cache = null))
    }

    /** Descarga lo necesario y lo guarda en el móvil; renombra las actividades recientes si el usuario lo quiere. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun sync() {
        val c = client() ?: return
        try {
            val now = today()
            val athlete = c.athlete()
            val wellness = c.wellness(now.plusDays(-365), now)
            val activities = c.activities(now.plusDays(-365), now)
            val renamed = if (data.profile?.renameActivities != false) renameRecent(c, activities, now) else data.renamed
            val fixed = activities.map { a ->
                val id = a["id"].str()
                val title = activityTitle(a)
                if (id != null && id in renamed && title != null) kotlinx.serialization.json.JsonObject(
                    a + ("name" to kotlinx.serialization.json.JsonPrimitive(title))) else a
            }
            save(data.copy(cache = IntervalsCache(athlete, wellness, fixed, now.toString()).plausible(), renamed = renamed))
        } catch (e: IntervalsException) {
            throw intervalsFailed(e)
        } finally {
            c.close()
        }
    }

    /** Adónde va «Enviar al reloj»: directo a Garmin Connect si está conectado; si no, a intervals.icu; null: a ningún sitio. */
    val watchRoute: String? get() = when {
        garminConnected -> "Garmin Connect"
        linkedAthlete != null -> "intervals.icu"
        else -> null
    }

    /** Lo que se dice al enviar al reloj. */
    val watchSentText: String get() = if (garminConnected) "Enviada a Garmin Connect: llegará a tu reloj al sincronizarlo"
        else "Enviada a intervals.icu: llegará a tu reloj si tienes la sincronización activada"

    /** Las sesiones de hoy (o solo la del deporte indicado) en el formato del reloj: para el relevo de Garmin, el Apple Watch y Health Connect. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun watchWorkouts(sport: String? = null): List<WatchWorkout> {
        val planner = planner()
        val day = planner.day(today())
        val items = day.items.filter { sport == null || it.sport == sport }
        check(items.isNotEmpty()) { "Hoy no hay sesiones que enviar" }
        val physio = planner.physiology ?: Profile(activeSports = listOf("running"))
        val date = day.date.toString()
        val daySports = day.items.map { WATCH_SPORT[it.sport] ?: "other" }.distinct()
        return items.map { item ->
            (item.session?.let { watchWorkout(it, date, physio) }
                ?: watchStrength(strengthScreen(item, date, data.sets, data.customExercises), "Brivel · ${item.title}").let { w ->
                    // Sin ejercicios que se apunten serie a serie (equilibrio): un paso abierto con la lista
                    if (w.blocks.isNotEmpty()) w else w.copy(blocks = listOf(WatchBlock(1,
                        listOf(WatchStep("active", seconds = item.durationMin * 60, note = item.hint.take(500))))))
                }).copy(daySports = daySports)
        }
    }

    /** El patrón de un ejercicio de `WatchStep.exercise`, para que cada plataforma elija su tipo de ejercicio más cercano. */
    fun watchPattern(exercise: String): String? = exerciseInfo(exercise, data.customExercises)?.pattern

    private fun sentToday(): Set<String> = store.read(WATCH_SENT_KEY)?.takeIf { it.startsWith(today().toString() + "|") }
        ?.substringAfter("|")?.split(",")?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    private fun rememberSent(date: String, sports: Set<String>) = store.write(WATCH_SENT_KEY, "$date|${sports.joinToString(",")}")

    /**
     * Quita de Garmin lo enviado hoy que ya no está en el plan (sesión movida, «hoy no puedo», otro deporte sin reenviar).
     * Sin nada que quitar no llama a la red. shortcut: solo conoce lo enviado desde este dispositivo; si hiciera falta
     * en todos, guardarlo en AppData (cambia el formato).
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun retireFromWatch() {
        val link = data.garminLink ?: return
        val sent = sentToday()
        if (sent.isEmpty()) return
        val plan = planner().day(today()).items.map { WATCH_SPORT[it.sport] ?: "other" }.toSet()
        if ((sent - plan).isEmpty()) return
        try {
            garminClient.pruneWorkouts(link.token, today().toString(), plan.toList())
        } catch (e: GarminException) {
            if (e.status == 401) clearGarminLink()
            throw e
        }
        rememberSent(today().toString(), sent intersect plan)
    }

    /** Envía al reloj las sesiones de hoy o solo la del deporte indicado: por Garmin Connect o por intervals.icu. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun sendToday(sport: String? = null): List<String> {
        data.garminLink?.let { link ->
            val workouts = watchWorkouts(sport)
            try {
                garminClient.sendWorkouts(link.token, json.encodeToString(workouts))
            } catch (e: GarminException) {
                if (e.status == 401) clearGarminLink()  // desconectado desde Garmin Connect o desde otro dispositivo
                throw e
            }
            rememberSent(workouts.first().date, sentToday() + workouts.map { it.sport })
            return workouts.map { it.name.removePrefix("Brivel · ") }
        }
        val c = client() ?: throw IllegalStateException("Conecta antes intervals.icu o Garmin en Perfil → Ajustes.")
        try {
            val planner = planner()
            val day = planner.day(today())
            val items = day.items.filter { sport == null || it.sport == sport }
            check(items.isNotEmpty()) { "Hoy no hay sesiones que enviar" }
            val physio = planner.physiology ?: Profile(activeSports = listOf("running"))
            val events: List<WorkoutEvent> = items.map { item ->
                when {
                    item.session != null -> workoutEvent(item.session, day.date, physio, key = item.slot)
                    item.healthStrength != null -> strengthEvent(item.healthStrength.copy(exercises = item.exercises), day.date)
                    else -> WorkoutEvent(startDateLocal = "${day.date}T00:00:00", type = "WeightTraining",
                        name = "Brivel · Fuerza", movingTime = item.durationMin * 60,
                        description = (listOf(item.hint, "") + item.exercises.map { "• $it" } + listOfNotNull(item.notes))
                            .joinToString("\n"),
                        externalId = "brivel-${day.date}-strength")
                }
            }
            c.upsertWorkouts(events)
            return events.map { it.name.removePrefix("Brivel · ") }
        } catch (e: IntervalsException) {
            throw intervalsFailed(e)
        } finally {
            c.close()
        }
    }

    // ------------------------------------------------------------ registro de fuerza

    /** Apunta un ejercicio hecho de una vez: `sets` series iguales (sustituye lo apuntado ese día en ese ejercicio). */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun logLift(date: String, exercise: String, weightKg: Double?, reps: Int, sets: Int) {
        require(date <= today().toString()) { "No se puede apuntar una sesión futura" }
        require(reps in 1..100 && sets in 1..20 && (weightKg == null || weightKg in 0.0..MAX_LIFT_KG)) { "Revisa el peso y las repeticiones" }
        val name = exerciseName(exercise)
        save(data.copy(sets = data.sets.filterNot { it.date == date && it.exercise == name } +
            (1..sets).map { SetLog(date, name, it, weightKg, reps) }))
    }

    fun liftHint(exerciseLine: String): LiftHint = liftHint(daySummaries(data.sets), exerciseLine)

    /** La sesión de fuerza de ese día serie a serie, o null si ese día no tiene fuerza. */
    fun strengthScreen(date: String): StrengthScreen? = cached("strength", date) {
        day(date).items.firstOrNull { it.isStrength }?.let { item ->
            val s = strengthScreen(item, date, data.sets, data.customExercises)
            s.copy(exercises = s.exercises.map { e -> e.copy(original = originalOf(e.name, date)) })
        }
    }

    /** Los ejercicios se cambian en las sesiones de hoy en adelante: las pasadas se quedan como se hicieron. */
    fun canSwapExercises(date: String): Boolean = date >= today().toString()

    /** El ejercicio del plan que `name` sustituye ese día, o null si no es un cambio. */
    private fun originalOf(name: String, date: String): String? =
        data.swaps.map { it.original }.distinct().firstOrNull { it != name && swapped(it, data.swaps, date) == name }
            ?: rotationOrigin(name, date)

    /** El ejercicio del plan del que `name` es la variante de este bloque, o null si no la puso la rotación. */
    private fun rotationOrigin(name: String, date: String): String? =
        day(date).items.firstOrNull { it.isStrength }?.rotatedFrom?.get(name)

    /**
     * Cambia `current` por `replacement` desde `date` (la sesión que se ve) en adelante; los días anteriores siguen con
     * el que se hizo. `replacement` igual al ejercicio del plan, o null, vuelve a él. Si `current` es la variante que puso
     * la rotación, el cambio se guarda sobre el ejercicio del plan: vale también en los bloques siguientes, y volver al del
     * plan lo deja fijo (deja de rotar).
     */
    @Throws(Exception::class)
    fun swapExercise(date: String, current: String, replacement: String?) {
        require(canSwapExercises(date)) { "Solo se puede cambiar en las sesiones de hoy en adelante" }
        val original = originalOf(current, date) ?: current
        val to = if (rotationOrigin(current, date) != null) replacement ?: original else replacement?.takeIf { it != original }
        require(to == null || to == original || swapOptions(original, data.customExercises).any { it.name == to }) { "Ese ejercicio no es del mismo tipo" }
        save(data.copy(swaps = data.swaps.filterNot { it.original == original && it.since == date } +
            ExerciseSwap(date, original, to)))
    }

    /** El día más reciente de la última semana (hoy incluido) con sesión de fuerza, o null. */
    fun lastStrengthDate(): String? = (0..6).map { today().plusDays(-it).toString() }.firstOrNull { strengthScreen(it) != null }

    /**
     * Apunta o corrige la serie `set` (desde 1) de un ejercicio; `reps` son segundos en los ejercicios por tiempo; `rir`:
     * las repeticiones que te quedaban (null: sin apuntar). Al corregirla conserva su tipo.
     */
    @Throws(Exception::class)
    fun logSet(date: String, exercise: String, set: Int, weightKg: Double?, reps: Int, rir: Int?) =
        logSet(date, exercise, set, weightKg, reps, rir,
            data.sets.lastOrNull { it.date == date && it.exercise == exercise && it.set == set }?.kind)

    /** Como la anterior, con el tipo de la serie (SET_KINDS: calentamiento, descendente o al fallo; null: normal). */
    @Throws(Exception::class)
    fun logSet(date: String, exercise: String, set: Int, weightKg: Double?, reps: Int, rir: Int?, kind: String?) {
        require(date <= today().toString()) { "No se puede apuntar una sesión futura" }
        require(exercise.isNotBlank() && set in 1..20 && reps in 1..600 && (weightKg == null || weightKg in 0.0..MAX_LIFT_KG) &&
            (rir == null || rir in 0..10)) { "Revisa el peso y las repeticiones" }
        requireInternal(kind == null || kind in SET_KINDS) { "Tipo de serie no válido" }
        save(data.copy(sets = data.sets.filterNot { it.date == date && it.exercise == exercise && it.set == set } +
            SetLog(date, exercise, set, weightKg, reps, rir, kind)))
    }

    /** Qué serie toca en la sesión de ese día después de apuntar una en el ejercicio `current`; null: sesión completa. */
    fun nextSet(date: String, current: Int): NextSet? = strengthScreen(date)?.let { nextSet(it.exercises, current) }

    /**
     * Dónde seguir al abrir la sesión de ese día (R4 P-05): la serie que toca tras la última apuntada, alternando las
     * superseries como `nextSet`; sin ninguna, la primera. null: sesión completa o sin fuerza.
     */
    fun resumeSet(date: String): NextSet? {
        val exercises = strengthScreen(date)?.exercises ?: return null
        val last = data.sets.lastOrNull { it.date == date }  // logSet pone la nueva al final
        return nextSet(exercises, exercises.indexOfFirst { it.name == last?.exercise }.coerceAtLeast(0))
    }

    /**
     * El botón que abre la fuerza de ese día en Hoy y en el Calendario (R3b C7): «Entrenar ahora»; con series apuntadas y sin
     * acabar, «Seguir · 1 de 4 series»; hecha (todas las series, o «La he hecho»), «Ver las series».
     */
    fun strengthAction(date: String): String = cached("strengthAction", date) {
        when {
            "strength" in day(date).doneSports -> STRENGTH_SEE
            data.sets.none { it.date == date } -> STRENGTH_START  // sin calcular la sesión: Hoy y el Calendario lo piden siempre
            else -> strengthScreen(date)?.exercises?.let { e -> strengthGoOn(e.sumOf { it.done.size }, e.sumOf { it.sets }) } ?: STRENGTH_START
        }
    }

    // ------------------------------------------------------------ entrenar ahora o apuntarla después (StrengthFlow.kt)

    /** Los botones de la fuerza de un día que no es futuro. Un día pasado sin apuntar no se entrena: solo se apunta. */
    fun strengthButtons(date: String): StrengthButtons {
        val day = day(date)
        val none = data.sets.none { it.date == date } && "strength" !in day.doneSports
        return StrengthButtons(strengthAction(date).takeUnless { none && date != today().toString() },
            STRENGTH_AFTER.takeIf { none && day.items.any { it.isStrength && it.exercises.isNotEmpty() } }, strengthHalf(date))
    }

    /** La fuerza de hoy con series y sin acabar; null si no se ha empezado, si ya está hecha o si el día ya pasó. */
    fun strengthHalf(date: String): StrengthHalf? {
        if (date != today().toString() || data.sets.none { it.date == date } || "strength" in day(date).doneSports) return null
        return strengthScreen(date)?.exercises?.let { e -> StrengthHalf(e.sumOf { it.done.size }, e.sumOf { it.sets }) }?.takeIf { it.done > 0 }
    }

    private fun storedTraining(): TrainingState? = store.read(TRAINING_KEY)?.let { runCatching { json.decodeFromString<TrainingState>(it) }.getOrNull() }
    private fun saveTraining(t: TrainingState?) = store.write(TRAINING_KEY, t?.let { json.encodeToString(it) })

    /** Al abrir la sesión de hoy sin acabar: empieza a contar, o sigue por donde iba. Otro día o ya hecha, no cuenta. */
    fun beginTraining(date: String) {
        if (date != today().toString() || "strength" in day(date).doneSports) return
        val t = storedTraining()?.takeIf { it.date == date }
        if (t?.startedAt == null) saveTraining(TrainingState(date, nowMillis(), t?.elapsed ?: 0))
    }

    /** «Seguir más tarde», o salir de la pantalla: lo que lleva se guarda y deja de contar. Sin ninguna serie, se olvida. */
    fun pauseTraining() {
        val t = storedTraining() ?: return
        val started = t.startedAt ?: return
        saveTraining(TrainingState(t.date, null, t.elapsed + (nowMillis() - started).coerceAtLeast(0)).takeIf { data.sets.any { it.date == t.date } })
    }

    /** «Entrenando · 12 min» con la sesión de ese día en marcha; null si no. */
    fun trainingText(date: String): String? =
        storedTraining()?.takeIf { it.date == date && it.startedAt != null && date == today().toString() }?.let { trainingText(it.minutes(nowMillis())) }

    /** «Terminar y guardar» y «Darla por terminada»: la fuerza de ese día queda hecha con las series apuntadas. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun finishTraining(date: String) {
        require(data.sets.any { it.date == date }) { "Aún no has apuntado ninguna serie" }
        pauseTraining()  // antes: «Deshacer» devuelve el entreno parado, no contando desde que se cerró
        undoable({ strengthSavedText(data.sets.count { it.date == date }) }) { closeStrengthDay(date) }
    }

    private fun closeStrengthDay(date: String) {
        if ("strength" !in day(date).doneSports) save(data.copy(manualDone = data.manualDone + ManualDone(date, "strength")))
        saveTraining(null)
        saveRest(null)
    }

    /** La lista de «Ya la he hecho»: cada ejercicio de ese día con lo que tocaba. */
    fun strengthDoneRows(date: String): List<DoneRow> = strengthScreen(date)?.exercises?.let(::doneRows) ?: emptyList()

    /** Guarda la lista de «Ya la he hecho», tal cual o corregida; los ejercicios con 0 series no se apuntan. */
    @Throws(Exception::class)
    fun saveStrengthDone(date: String, rows: List<DoneRow>) = undoable({ rows.sumOf { it.sets }.let { if (it == 0) "Fuerza: hecha" else strengthSavedText(it) } }) {
        require(date <= today().toString()) { "No se puede apuntar una sesión futura" }
        // Sin filas, una sesión que no se apunta serie a serie (equilibrio): solo queda hecha
        require(rows.isEmpty() || rows.any { it.sets > 0 }) { "Apunta al menos una serie" }
        require(rows.all { it.sets in 0..20 && it.reps in 1..600 && (it.weightKg == null || it.weightKg in 0.0..MAX_LIFT_KG) }) { "Revisa el peso y las repeticiones" }
        val names = rows.map { it.exercise }.toSet()
        save(data.copy(sets = data.sets.filterNot { it.date == date && it.exercise in names } +
            rows.flatMap { r -> (1..r.sets).map { SetLog(date, r.exercise, it, r.weightKg, r.reps) } }))
        closeStrengthDay(date)
    }

    // ------------------------------------------------------------ el descanso entre series (Rest.kt)

    /** La hora en milisegundos desde 1970; los tests la fijan, como `today`. */
    var nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    private fun storedRest(): RestState? = store.read(REST_KEY)?.let { runCatching { json.decodeFromString<RestState>(it) }.getOrNull() }
    private fun saveRest(r: RestState?) = store.write(REST_KEY, r?.let { json.encodeToString(it) })

    /** El descanso de la sesión de ese día en este dispositivo: en marcha, o acabado hace menos de REST_KEEP_SECONDS. */
    fun rest(date: String): RestState? = storedRest()?.takeIf { it.date == date && nowMillis() - it.endsAt < REST_KEEP_SECONDS * 1000L }

    /**
     * «Serie hecha» de una serie nueva: la apunta y empieza el descanso de su ejercicio; en una superserie, solo al acabar
     * la ronda, y ninguno si la sesión ya está completa. «Deshacer» quita la serie y el descanso, y devuelve el de antes.
     * Corregir una serie ya apuntada es `logSet`, que no toca el descanso.
     */
    @Throws(Exception::class)
    fun setDone(date: String, exercise: String, set: Int, weightKg: Double?, reps: Int, kind: String?) = undoable({ setDoneText(exercise, set) }) {
        logSet(date, exercise, set, weightKg, reps, null, kind)
        val exercises = strengthScreen(date)?.exercises ?: emptyList()
        val i = exercises.indexOfFirst { it.name == exercise }
        val seconds = exercises.getOrNull(i)?.restSeconds ?: 0
        if (seconds > 0 && nextSet(exercises, i) != null) startRest(date, seconds, exercise, set) else saveRest(null)
    }

    /** Empieza un descanso de `seconds` s en la sesión de `date` (tras la serie `set` de `exercise`) y lo guarda con los datos. */
    fun startRest(date: String, seconds: Int, exercise: String = "", set: Int = 0) =
        saveRest(RestState(date, exercise, set, nowMillis() + seconds * 1000L, seconds))

    /** Cuándo acaba el descanso de esa sesión, en milisegundos desde 1970 (pasado si ya acabó); null si no hay. */
    fun restEnd(date: String): Long? = rest(date)?.endsAt

    /** −15 s o +15 s al descanso en marcha. Si con eso ya habría acabado, acaba ahora. */
    fun adjustRest(seconds: Int) {
        val r = storedRest() ?: return
        val now = nowMillis()
        if (r.endsAt > now) saveRest(r.copy(endsAt = maxOf(now, r.endsAt + seconds * 1000L)))
    }

    /** «Saltar»: el descanso acaba ya y se olvida. «Deshacer» lo devuelve con lo que le quede. */
    fun skipRest() = undoable({ REST_SKIPPED }) { saveRest(null) }

    /** El historial de un ejercicio: últimos días, gráfica y mejores marcas (Training.kt). */
    fun exerciseHistory(name: String): ExerciseHistory = exerciseHistory(name, data.sets, data.customExercises)

    /**
     * «Tus ejercicios» arriba de la Biblioteca (R3b C6): los que has apuntado y siguen en la biblioteca, del más reciente
     * al más antiguo, con su último día. Guardado hasta que cambian los datos (crítica de R10w: no recorrer las series en
     * cada pintado).
     */
    fun myExercises(): List<MyExercise> = cached("myExercises") {
        data.sets.groupBy { it.exercise }.filterKeys { exerciseInfo(it, data.customExercises) != null }
            .map { (name, sets) -> MyExercise(name, sets.maxOf { it.date }) }.sortedWith(compareByDescending<MyExercise> { it.last }.thenBy { it.name })
    }

    /** Los discos por lado para ese peso con la barra de 20 kg; null si no se puede montar. */
    fun plates(weightKg: Double): String? = platesText(weightKg)

    // ------------------------------------------------------------ tests de campo (FieldTests.kt)

    /** Apunta el resultado de un test tal como se escribe (parseTestResult): ritmo, distancia, vatios o pulso. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveTestResult(date: String, kind: String, main: String, hr: String?) = saveFieldTest(parseTestResult(date, kind, main, hr))

    /** Cómo le fue una carrera (EFFORTS) a quien empieza; devuelve el aviso, que dice si sus rodajes ya llevan ritmo. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun rateRun(id: String, effort: String): String {
        requireInternal(effort in EFFORTS) { "Esa respuesta no existe" }
        val before = planner().physiology?.easyPace
        save(data.copy(efforts = data.efforts + (id to effort)))
        return if (before == null && planner().physiology?.easyPace != null) "Hecho: tus rodajes ya llevan ritmo en min/km"
        else "Apuntado"
    }

    /** Apunta el resultado de un test (hoy o pasado); otro del mismo día, deporte y tipo lo sustituye. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveFieldTest(test: FieldTest) {
        test.check()
        require(test.date <= today().toString()) { "No se puede apuntar un test futuro" }
        save(data.copy(fieldTests = data.fieldTests.filterNot { it.date == test.date && it.sport == test.sport && it.kind == test.kind } + test))
    }

    // ------------------------------------------------------------ medidas corporales (Training.kt)

    /** Apunta una medida de hoy; otra de hoy del mismo tipo la sustituye. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun logMeasure(kind: String, value: Double) = logMeasure(kind, value, today().toString())

    /** Apunta una medida de ese día (hoy o pasado); otra del mismo día y tipo la sustituye. */
    @Throws(Exception::class)
    fun logMeasure(kind: String, value: Double, date: String) {
        val m = MEASURES[kind] ?: throw InternalError("Medida no válida")
        require(date <= today().toString()) { "No se puede apuntar una medida futura" }
        m.error(value)?.let { throw IllegalArgumentException(it) }
        save(data.copy(measurements = data.measurements.filterNot { it.date == date && it.kind == kind } + BodyMeasure(date, kind, value)))
    }

    fun deleteMeasure(date: String, kind: String) =
        save(data.copy(measurements = data.measurements.filterNot { it.date == date && it.kind == kind }))

    /**
     * «Borrar la serie»: las siguientes de ese ejercicio y día bajan un número para que no queden huecos. El descanso que
     * empezó con ella se va; se deshace con «Deshacer» (R4 P-02: el camino fijo de «Serie hecha»).
     */
    fun deleteSet(date: String, exercise: String, set: Int) = undoable({ setDeletedText(exercise, set) }) {
        save(data.copy(sets = data.sets.mapNotNull {
            when {
                it.date != date || it.exercise != exercise || it.set < set -> it
                it.set == set -> null
                else -> it.copy(set = it.set - 1)
            }
        }))
        val r = storedRest()
        if (r != null && r.date == date && r.exercise == exercise && r.set >= set) saveRest(r.copy(set = r.set - 1).takeIf { r.set > set })
    }

    // ------------------------------------------------------------ datos de salud del móvil

    /** Guarda lo leído de Health Connect o Apple Salud (lo lee cada plataforma con su permiso). */
    fun importHealth(snapshot: HealthSnapshot) {
        // Una lectura vacía (permiso retirado, Health Connect no disponible) no borra lo que ya había: para eso, "Olvidar"
        if (snapshot.days.isEmpty() && snapshot.workouts.isEmpty() && data.health != null) return
        save(data.copy(health = snapshot.plausible()))
    }

    fun clearHealth() = save(data.copy(health = null))

    /** Un envío de Garmin ya descifrado en el dispositivo (el JSON que prepara el relevo). */
    @Throws(Exception::class)
    fun importGarmin(delivery: String) = importGarmin(json.decodeFromString<GarminDelivery>(delivery))

    private fun importGarmin(d: GarminDelivery) {
        if (d.v != 1) throw GarminException(0, GARMIN_NEWER)
        save(data.copy(garmin = mergeGarmin(data.garmin, d, today()).plausible()))
        for (f in d.files) addGarminFile(f)
    }

    /**
     * El fichero que grabó el reloj se guarda como una actividad más, con el mismo camino que una importada a mano,
     * y con su id, que es el del resumen: así el detalle sustituye al resumen en vez de salir dos veces.
     *
     * Un fichero que no se puede leer no tira abajo el envío entero: lo demás ya está guardado y el resumen de esa
     * misma actividad sigue llegando aparte, que es lo que se veía hasta ahora.
     */
    private fun addGarminFile(f: GarminFile) {
        // readActivity rechaza con IllegalArgumentException lo que no sabe leer, y Base64.decode lo mismo con un
        // texto roto. No se avisa al usuario: él no pidió este fichero y su resumen sigue llegando por su cuenta
        val read = try {
            readActivity(Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(f.bytes))  // el relevo no pone relleno
        } catch (_: IllegalArgumentException) {
            return
        }
        val file = read.files.first()  // el fichero es el de ese resumen: las demás partes llegan con el suyo
        if (localStart(file.start).take(10) > today().toString()) return  // fecha futura: el reloj iba mal
        addActivity(file, GARMIN_SOURCE + (f.device ?: ""), f.id)
    }

    /** Lo de Garmin guardado en este dispositivo, al desconectar. */
    fun clearGarmin() = save(data.copy(garmin = null))

    /** Cuándo llegó el último envío de Garmin, o null sin datos de Garmin. */
    fun garminSyncedAt(): String? = data.garmin?.syncedAt

    // Una función y no una propiedad: así la web (que tiene su propio cliente) no arrastra ktor en su paquete
    private val garminClient: GarminClient get() = GarminClient(GARMIN_URL, httpEngine)

    /** Conectado a Garmin en este dispositivo o en otro de la misma sesión de sincronización. */
    val garminConnected: Boolean get() = data.garminLink != null

    /** La conexión en JSON para la web, que descifra con WebCrypto (web/src/garmin.ts); null sin conexión. */
    fun garminLinkJson(): String? = data.garminLink?.let { json.encodeToString(it) }

    /** Guarda la conexión recién hecha (la web, tras recoger el buzón); la sincronización la lleva a los demás. */
    fun setGarminLink(privateKey: String, publicKey: String, token: String) {
        save(data.copy(garminLink = GarminLink(privateKey, publicKey, token, today().toString())))
        acceptGarminPolicy()
    }

    /** Conectado con una política anterior a la vigente: no se descarga nada hasta que se acepte (política, apartado 13). */
    val garminNeedsConsent: Boolean
        get() = garminConnected && store.read(GARMIN_CONSENT_KEY)?.endsWith(" $GARMIN_POLICY_VERSION") != true

    fun acceptGarminPolicy() = store.write(GARMIN_CONSENT_KEY, "${today()} $GARMIN_POLICY_VERSION")

    /** Sin conexión con Garmin (desconectada aquí o desde Garmin Connect); lo descargado se queda. */
    fun clearGarminLink() {
        save(data.copy(garminLink = null))
        store.write(GARMIN_CONSENT_KEY, null)
    }

    /**
     * Primer paso de conectar: crea las claves y devuelve la dirección de Garmin que la app abre en el navegador; al
     * volver (brivel://garmin), `finishGarmin`. Requiere el consentimiento en la pantalla.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun startGarmin(): String {
        val keys = newGarminKeys()
        val (url, state) = garminClient.start(keys.publicKey)
        secrets.write(GARMIN_KEY, encodeKey(keys.privateKey))
        secrets.write(GARMIN_PUB, encodeKey(keys.publicKey))
        secrets.write(GARMIN_STATE, state)
        return url
    }

    /** De vuelta de Garmin (la dirección completa, brivel://garmin?codigo=…): recoge el buzón y lo descarga. Cuántos envíos llegaron. */
    @Throws(Exception::class)
    suspend fun finishGarmin(callback: String): Int {
        // Una vuelta sin código no es de Garmin (otra app puede abrir brivel://garmin): no gasta la conexión a medias
        val code = Url(callback).parameters["codigo"] ?: throw GarminException(0, GARMIN_EXPIRED)
        val state = secrets.read(GARMIN_STATE) ?: throw GarminException(0, GARMIN_EXPIRED)
        try {
            val token = garminClient.claimWithRetry(state, code)
            setGarminLink(secrets.read(GARMIN_KEY)!!, secrets.read(GARMIN_PUB)!!, token)
        } finally {
            for (k in listOf(GARMIN_KEY, GARMIN_PUB, GARMIN_STATE)) secrets.write(k, null)
        }
        return pullGarmin()
    }

    /** Descarga lo pendiente, lo abre aquí y lo guarda; después el servidor lo borra. Sin conexión con Garmin, 0. */
    @Throws(Exception::class)
    suspend fun pullGarmin(): Int {
        val link = data.garminLink ?: return 0
        if (garminNeedsConsent) throw GarminException(0, GARMIN_PAUSED)  // los envíos esperan cifrados en el relevo
        val keys = GarminKeys(decodeKey(link.privateKey), decodeKey(link.publicKey))
        var count = 0
        while (true) {
            val (items, more) = try {
                garminClient.inbox(link.token)
            } catch (e: GarminException) {
                // Desconectado desde Garmin Connect o desde otro dispositivo: el servidor ya lo borró todo
                if (e.status == 401) clearGarminLink()
                throw e
            }
            if (items.isEmpty()) return count
            for ((_, sealed) in items) readOrNull(sealed, keys)?.let(::importGarmin)
            garminClient.ack(link.token, items.last().first)
            count += items.size
            if (!more) return count
        }
    }

    /** Un envío que no se puede leer no atasca los de detrás: null, y el buzón lo borra. Si es de una versión más nueva, espera. */
    @Suppress("TooGenericExceptionCaught")  // cada plataforma falla a su manera al descifrar
    private suspend fun readOrNull(sealed: ByteArray, keys: GarminKeys): GarminDelivery? = try {
        json.decodeFromString<GarminDelivery>(openGarmin(sealed, keys))
    } catch (e: GarminException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Desconecta en Garmin y en el servidor, para todos los dispositivos de la sesión; lo descargado se queda. */
    @Throws(Exception::class)
    suspend fun disconnectGarmin() {
        data.garminLink?.let { garminClient.disconnect(it.token) }
        clearGarminLink()
    }

    /** Límites de las zonas de FC para repartir los pulsos de cada entrenamiento al leerlos del móvil. */
    fun zoneBounds(measuredMaxHr: Double?): List<Double> =
        heartRateZoneBounds(data.profile, today(), measuredMaxHr, data.health?.workouts ?: emptyList())  // los de la lectura anterior

    // ------------------------------------------------------------ recordatorio diario

    /** Recordatorio opcional a esa hora (0–23); null lo apaga. Cada plataforma lo programa. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun setReminder(hour: Int?) {
        require(hour == null || hour in 0..23) { "La hora va de 0 a 23" }
        save(data.copy(reminderHour = hour))
    }

    /**
     * Qué dice el recordatorio de ese día: solo lo que toca, sin mensajes comerciales ni reproches.
     * null si no hay nada que recordar (sin objetivo, descanso o ya hecho): ese día no se avisa.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun reminderText(date: String): String? {
        if (needsOnboarding) return null
        val day = planner().day(LocalDate.parse(date))
        val pending = day.items.filter { it.slot !in day.doneSports && it.sport !in day.doneSports }.takeIf { it.isNotEmpty() } ?: return null
        return pending.joinToString(" y ") { item ->
            (if (item.isStrength) item.title else "${SPORT_LABEL[item.sport]} · ${item.title}") + ", ${item.durationMin} min"
        }
    }

    // ------------------------------------------------------------ otros dispositivos (docs/SINCRONIZACION.md)

    /** El código guardado en el almacén seguro: se puede volver a enseñar para añadir otro dispositivo. */
    val syncCode: String? get() = secrets.read(SYNC_CODE_KEY)

    private suspend fun syncerFor(code: SyncCode): Syncer {
        val keys = deriveKeys(code)
        return Syncer(this, store, keys, SyncClient(SYNC_URL, keys.bearer, httpEngine))
    }

    private fun startSync(code: SyncCode) {
        secrets.write(SYNC_CODE_KEY, code.text)
        recordSyncConsent()
    }

    /** Apunta la fecha y la versión de la política aceptada (CUMPLIMIENTO #6). También la web, al activar o unirse. */
    internal fun recordSyncConsent() = store.write(SYNC_CONSENT_KEY, "${today()} $PRIVACY_POLICY_VERSION")
    internal fun clearSyncConsent() = store.write(SYNC_CONSENT_KEY, null)

    /** Si lo aceptado es la política vigente. Si cambió lo que se sube, hay que volver a aceptarla (política, apartado 13). */
    internal val syncConsentCurrent: Boolean get() = store.read(SYNC_CONSENT_KEY)?.endsWith(" $PRIVACY_POLICY_VERSION") == true

    /** La sincronización está activada pero con una política anterior: no se sube nada hasta que se acepte la nueva. */
    val syncNeedsConsent: Boolean get() = syncCode != null && !syncConsentCurrent

    fun acceptSyncPolicy() = recordSyncConsent()

    /** Código nuevo: sube los datos de este móvil y devuelve el código. Requiere el consentimiento en la pantalla. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun createSync(): String {
        val code = SyncCode.generate()
        syncerFor(code).sync(create = true)
        startSync(code)
        return code.text
    }

    /** Unirse con el código de otro dispositivo: junta los datos de aquí con los de la copia sin borrar nada. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun joinSync(text: String) {
        val code = SyncCode.parse(text) ?: throw IllegalArgumentException(SYNC_BAD_CODE)
        joining { syncerFor(code).sync() }
        startSync(code)
    }

    /** Sincroniza si está activado. Devuelve el aviso si los dos dispositivos cambiaron lo mismo; null si no. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun syncDevices(): String? {
        val code = syncCode?.let { SyncCode.parse(it) } ?: return null
        if (!syncConsentCurrent) return null  // en pausa: la tarjeta de sincronización pide aceptar la política nueva
        return conflictMessage(syncerFor(code).sync().conflicts)
    }

    /** Deja de sincronizar en este móvil; la copia del servidor y los datos de aquí se quedan. */
    fun forgetSync() {
        secrets.write(SYNC_CODE_KEY, null)
        store.write(SYNC_STATE_KEY, null)
        store.write(SYNC_CONSENT_KEY, null)
    }

    /** Borra la copia del servidor (RGPD art. 17); los datos de este móvil se quedan. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun deleteSync() {
        val code = syncCode?.let { SyncCode.parse(it) } ?: return
        syncerFor(code).deleteRemote()
        forgetSync()
    }

    // ------------------------------------------------------------ actividades propias (Activities.kt)

    fun activities(): List<ActivityRow> = cached("activities") { activityRows(data.activities) }

    private fun detailOf(id: String): ActivityDetail? =
        store.read(DETAIL_KEY + id)?.let { runCatching { json.decodeFromString<ActivityDetail>(it) }.getOrNull() }

    /** El detalle de una actividad propia; las gráficas y el recorrido, solo en el dispositivo que la importó o grabó. */
    fun activity(id: String): ActivityScreen? =
        data.activities.firstOrNull { it.id == id }?.let { activityScreen(it, detailOf(id), gearOf(data, id), zoneBounds()) }
            ?: deviceActivity(id)

    /** Una actividad del reloj o de Salud: su resumen, sin series. */
    private fun deviceActivity(id: String): ActivityScreen? {
        val device = data.deviceData(today()) ?: return null
        val a = device.activities.firstOrNull { it["id"].str() == id } ?: return null
        return deviceActivityScreen(a, doneTitle(a, device), a["brivel_source"].str())
    }

    /**
     * Importa un archivo FIT, GPX o TCX; devuelve el id de la actividad (de la primera, en un triatlón). Importar otra vez el mismo archivo la sustituye.
     * Son dos fases: [readActivity] (lenta, pura, vale en cualquier hilo) y [addRead] (toca la caché y el almacén: solo
     * en el hilo de la interfaz). Quien pueda, que lea fuera del hilo principal y apunte en él.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun importFit(bytes: ByteArray): String = addRead(readActivity(bytes))

    /** Apunta lo que leyó [readActivity]. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun addRead(read: ReadActivity): String {
        require(read.files.all { localStart(it.start).take(10) <= today().toString() }) { "La actividad tiene una fecha futura: revisa la hora del dispositivo que la grabó" }
        return read.files.map { addActivity(it, read.format) }.first()
    }

    /** Lo mismo con el archivo en base64 (Swift no tiene un ByteArray de Kotlin a mano). */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun importFitBase64(text: String): String = importFit(Base64.decode(text))

    // shortcut: las zonas de FC salen del umbral estimado con tus entrenamientos, también con intervals.icu vinculado;
    // usar las zonas de intervals.icu si alguien nota la diferencia
    private fun zoneBounds(): List<Double> = heartRateZoneBounds(data.profile, today(), null,
        (combinedHealth(data.health, data.garmin)?.workouts ?: emptyList()) + data.activities.map { it.workout() })

    /**
     * Segundos al este de UTC en ese instante (segundos desde 1970): lo pone cada plataforma con la zona horaria del
     * dispositivo, para dar la hora local de una actividad. Sin ponerlo, la hora sale en UTC.
     */
    var utcOffsetSeconds: (Long) -> Int = { 0 }

    private fun localStart(epoch: Long): String = localTime(epoch + utcOffsetSeconds(epoch))

    /** Con [forcedId], la actividad se guarda con ese id en vez del suyo: lo usa el fichero que llega de Garmin, para
     *  que lleve el id de su resumen y lo sustituya. */
    private fun addActivity(file: FitFile, source: String, forcedId: String? = null): String {
        val (built, detail) = buildActivity(file, localStart(file.start), zoneBounds(), source)
        val activity = if (forcedId == null) built else built.copy(id = forcedId)
        store.write(DETAIL_KEY + activity.id, detail?.let { json.encodeToString(it) })
        save(data.copy(activities = (data.activities.filterNot { it.id == activity.id } + activity).sortedBy { it.start }))
        return activity.id
    }

    /** Borra la actividad, sus kilómetros en el material y las medallas que solo se cumplían con ella (una actividad mal grabada no deja nada). */
    fun deleteActivity(id: String) {
        val gone = data.activities.firstOrNull { it.id == id } ?: return
        val onGear = data.gearUses.any { it.activity == id }
        val medals = data.badges.size
        // Con «Deshacer»: vuelven la actividad, sus kilómetros en el material, las medallas y sus series (que están fuera de AppData)
        undoable({ activityDeletedText(onGear, medals - data.badges.size) }, listOf(DETAIL_KEY + id)) {
            store.write(DETAIL_KEY + id, null)
            val rest = data.copy(activities = data.activities.filterNot { it.id == id }, gearUses = data.gearUses.filterNot { it.activity == id })
            save(rest.copy(badges = revokeBadges(rest, gone.start.take(10), today())))
        }
    }

    // ------------------------------------------------------------ material (Gear.kt)

    fun gear(): GearScreen = cached("gear") { gearScreen(data) }

    /** Crea o cambia una zapatilla o una bici. Uno nuevo pasa a ser el que está en uso en su deporte. */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun saveGear(id: String?, name: String, sport: String, since: String, startKm: Double, limitKm: Double?) {
        val old = data.gear.firstOrNull { it.id == id }
        val gear = Gear(old?.id ?: "g${data.gear.size + 1}-${today()}-${name.hashCode().toUInt()}", name.trim(), old?.sport ?: sport,
            since, startKm, limitKm, old?.retired ?: false)
        validGear(gear)?.let { throw IllegalArgumentException(it) }
        save(data.copy(gear = if (old == null) listOf(gear) + data.gear else data.gear.map { if (it.id == gear.id) gear else it }))
    }

    /** Lo pone en uso: las actividades nuevas de su deporte se le apuntan a él. */
    fun useGear(id: String) {
        val gear = data.gear.firstOrNull { it.id == id } ?: return
        save(data.copy(gear = listOf(gear.copy(retired = false)) + data.gear.filterNot { it.id == id }))
    }

    /** Retirado: conserva sus kilómetros y deja de apuntarse actividades. */
    fun retireGear(id: String) = save(data.copy(gear = data.gear.map { if (it.id == id) it.copy(retired = true) else it }))

    fun deleteGear(id: String) =
        save(data.copy(gear = data.gear.filterNot { it.id == id }, gearUses = data.gearUses.filterNot { it.gear == id }))

    /** Pasa una actividad a otro material del mismo deporte (la hiciste con las otras zapatillas). */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun moveGearUse(activity: String, gearId: String) {
        val use = data.gearUses.firstOrNull { it.activity == activity }
        val from = data.gear.firstOrNull { it.id == use?.gear }
        val to = data.gear.firstOrNull { it.id == gearId }
        requireInternal(use != null && from != null && to != null && from.sport == to.sport) { "Ese material no es del mismo deporte" }
        save(data.copy(gearUses = data.gearUses.map { if (it.activity == activity) it.copy(gear = gearId) else it }))
    }

    // ------------------------------------------------------------ grabar con el GPS del móvil (Recorder.kt)

    private var recording: Recording? = store.read(RECORDING_KEY)?.let { runCatching { json.decodeFromString<Recording>(it) }.getOrNull() }

    private fun keep(r: Recording?) {
        recording = r
        store.write(RECORDING_KEY, r?.let { json.encodeToString(it) })
    }

    /** Lo que se está grabando; null si no hay nada en marcha. `time`: ahora, en segundos desde 1970. */
    fun recordingView(time: Long): RecordingView? = recording?.view(time)

    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun startRecording(sport: String, time: Long) {
        require(recording == null) { "Ya hay una actividad grabándose: termínala o descártala" }
        require(sport in RECORD_SPORTS) { "Con el móvil se graba carrera, bici o caminata" }
        keep(Recording(sport, time))
    }

    /** Un punto del GPS. Se guarda cada 20 puntos: si la app se cierra, la grabación sigue donde estaba. */
    fun recordPoint(time: Long, lat: Double, lon: Double, altitude: Double?, accuracy: Double) {
        val r = recording ?: return
        if (!r.add(time, lat, lon, altitude, accuracy)) return
        if (r.points.size % 20 == 0) keep(r)
    }

    fun pauseRecording(time: Long) { recording?.let { it.pause(time); keep(it) } }
    fun resumeRecording(time: Long) { recording?.let { it.resume(time); keep(it) } }
    fun discardRecording() = keep(null)

    /**
     * Termina y guarda la actividad; devuelve su id. Solo en pausa: terminar va en dos pasos, «Pausar» y después
     * FINISH_RECORDING, nunca con «Deshacer» (decisión 5 del director, R4 P-06). Sin recorrido no se guarda nada y la
     * grabación sigue ahí.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    fun finishRecording(): String {
        val r = recording
        require(r != null) { "No hay ninguna actividad grabándose" }
        require(r.points.size >= 2) { "El GPS no ha registrado ningún recorrido y no hay nada que guardar. La próxima vez, sal al aire libre y espera a que empiece a contar la distancia." }
        require(r.pausedAt != null) { PAUSE_FIRST }
        val id = addActivity(r.file(), "gps")
        keep(null)
        return id
    }

    // ------------------------------------------------------------ tus datos

    /** Todo lo guardado, en JSON (portabilidad, RGPD art. 20), con las series de las actividades propias que tenga este dispositivo. La clave de intervals.icu no se incluye. */
    /** El nombre del archivo de «Exportar mis datos», igual en las tres: brivel-datos-AAAA-MM-DD.json. */
    fun exportFileName(): String = "brivel-datos-${today()}.json"

    fun exportJson(): String {
        val pretty = Json { prettyPrint = true; encodeDefaults = true }
        val details = data.activities.mapNotNull { a -> detailOf(a.id)?.let { a.id to pretty.encodeToJsonElement(ActivityDetail.serializer(), it) } }
        val all = pretty.encodeToJsonElement(AppData.serializer(), data.copy(garminLink = null)) as kotlinx.serialization.json.JsonObject
        return pretty.encodeToString(kotlinx.serialization.json.JsonObject(all + ("activityDetails" to kotlinx.serialization.json.JsonObject(details.toMap()))))
    }

    /** Borra todo del móvil, clave incluida, y deja de sincronizar: si no, la próxima sincronización lo borraría también en el servidor. */
    /** El texto de la confirmación de «Borrar todo» en este dispositivo («móvil», «iPhone», «navegador»). */
    fun deleteAllText(device: String): String = deleteAllMessage(device, garminConnected, syncCode != null)

    /**
     * «Borrar todo» en las apps: antes desconecta Garmin, porque si no su servidor seguiría mandando los datos al relevo.
     * Sin red no borra nada (UX-R03c-006). La web desconecta con su propio cliente (web/src/garmin.ts) y llama a deleteAll.
     */
    @Throws(Exception::class)  // Swift recibe el error en vez de cerrarse la app
    suspend fun deleteAllAndDisconnect() {
        if (garminConnected) runCatching { disconnectGarmin() }.onFailure {
            if (it is CancellationException) throw it
            throw IllegalStateException(DELETE_GARMIN_FAILED, it)
        }
        deleteAll()
    }

    fun deleteAll() {
        data.activities.forEach { store.write(DETAIL_KEY + it.id, null) }
        keep(null)  // la grabación a medias
        STORE_KEYS.forEach { store.write(it, null) }
        SECRET_KEYS.forEach { secrets.write(it, null) }
        data = AppData()
        lastUndo = null  // «Deshacer» nunca devuelve lo borrado
    }
}

/**
 * Segundos desde 1970 → «AAAA-MM-DDTHH:MM:SS», sin zonas horarias: quien llama suma antes el desfase local. A mano porque en
 * JavaScript las conversiones de zona de kotlinx-datetime arrastran una librería aparte (@js-joda) que la web no lleva.
 */
internal fun localTime(seconds: Long): String {
    val time = seconds.mod(86400L).toInt()
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "${LocalDate.fromEpochDays(seconds.floorDiv(86400L).toInt())}T${two(time / 3600)}:${two(time % 3600 / 60)}:${two(time % 60)}"
}

/** La fecha de hoy en la zona horaria del móvil. */
@OptIn(kotlin.time.ExperimentalTime::class)
fun systemToday(): LocalDate = kotlin.time.Clock.System.todayIn(TimeZone.currentSystemDefault())
