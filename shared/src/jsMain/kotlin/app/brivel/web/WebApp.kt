@file:OptIn(ExperimentalJsExport::class)

package app.brivel.web

// Puente de la versión web: el mismo controlador que las apps, con los datos en el navegador. Las pantallas salen en
// JSON para que la interfaz (web/) reciba objetos planos de JavaScript.

import app.brivel.app.CHART_DAYS
import app.brivel.app.FailedAction
import app.brivel.app.GARMIN_DOWN
import app.brivel.app.GARMIN_EXPIRED
import app.brivel.app.GARMIN_NEWER
import app.brivel.app.GARMIN_NOT_LINKED
import app.brivel.app.GARMIN_ACCEPT
import app.brivel.app.GARMIN_PAUSED_TITLE
import app.brivel.app.GARMIN_POLICY_CHANGED
import app.brivel.app.GARMIN_SLOW
import app.brivel.app.GARMIN_UNLINKED
import app.brivel.app.NETWORK_TEXT
import app.brivel.app.UNEXPECTED_TEXT
import app.brivel.app.userMessage
import app.brivel.app.MEASURE_DAYS
import app.brivel.app.Metric
import app.brivel.app.chartPeriodLabel
import app.brivel.app.chartView
import app.brivel.app.CONNECT_ACTION
import app.brivel.app.EDIT_TODAY_CLOSED
import app.brivel.app.EDIT_TODAY_DONE
import app.brivel.app.EDIT_TODAY_ENTER
import app.brivel.app.EDIT_TODAY_OPENED
import app.brivel.app.WIDGET_MOVE_CANCELLED
import app.brivel.app.WIDGET_REMOVE
import app.brivel.app.CONNECT_EMPTY_WEB
import app.brivel.app.EMPTY_GEAR
import app.brivel.app.EMPTY_RECORDS
import app.brivel.app.EMPTY_ROUTINES
import app.brivel.app.EMPTY_SESSIONS
import app.brivel.app.EMPTY_WEB_HEALTH
import app.brivel.app.CONNECT_LINE
import app.brivel.app.CONNECT_TEXT
import app.brivel.app.CONNECT_TITLE
import app.brivel.app.DELETE_GARMIN_FAILED
import app.brivel.app.DoneRow
import app.brivel.app.STRENGTH_HALF_TITLE
import app.brivel.app.STRENGTH_HALF_NOTE
import app.brivel.app.STRENGTH_FINISH
import app.brivel.app.STRENGTH_END_TITLE
import app.brivel.app.STRENGTH_END_SAVE
import app.brivel.app.STRENGTH_END_LATER
import app.brivel.app.STRENGTH_END_BACK
import app.brivel.app.STRENGTH_AFTER_TITLE
import app.brivel.app.STRENGTH_AFTER_NOTE
import app.brivel.app.STRENGTH_AFTER_SAVE
import app.brivel.app.STRENGTH_AFTER_SAVE_EDITED
import app.brivel.app.doneRowText as doneRowTextOf
import app.brivel.app.TEST_FIELDS
import app.brivel.app.EFFORTS
import app.brivel.app.EFFORT_LABEL
import app.brivel.app.EVIDENCE_MEANING
import app.brivel.app.GoalKind
import app.brivel.app.HEALTH_NOTICE
import app.brivel.app.NO_ROUTINE_ACTION
import app.brivel.app.NO_ROUTINE_TODAY
import app.brivel.app.TODAY_STRENGTH_START
import app.brivel.app.CustomExercise
import app.brivel.app.Routine
import app.brivel.app.KeyValueStore
import app.brivel.app.SPORT_LABEL
import app.brivel.app.BrivelApp
import app.brivel.app.UserProfile
import app.brivel.app.MAX_DAY_MINUTES
import app.brivel.app.MIN_AGE
import app.brivel.app.PICKABLE_CARDIO
import app.brivel.app.RaceInfo
import app.brivel.app.weekTimeText
import app.brivel.app.ageAllowed as ageAllowedCore
import app.brivel.app.goalLabel as labelOf
import app.brivel.app.toggleCardio as toggleCardioCore
import app.brivel.app.dateLabel as dateLabelCore
import app.brivel.app.chartDate as chartDateCore
import app.brivel.app.INTERVALS_ACCESS
import app.brivel.app.conflictMessage
import app.brivel.app.FIGURES
import app.brivel.app.ZONES
import app.brivel.app.polylines
import app.brivel.app.EQUIPMENT
import app.brivel.app.PATTERN_LABEL
import app.brivel.app.MEASURES
import app.brivel.app.OWN_SPORTS
import app.brivel.app.OWN_ZONES
import app.brivel.app.OwnSession
import app.brivel.app.SET_KINDS
import app.brivel.app.GEAR_LABEL
import app.brivel.app.SYNC_POLICY_CHANGED
import app.brivel.app.HISTORY_EMPTY
import app.brivel.app.IMPORT_TOO_BIG
import app.brivel.app.MAX_IMPORT_BYTES
import app.brivel.app.RESCUE_DISCARD
import app.brivel.app.RESCUE_SAVE
import app.brivel.app.RESCUE_TITLE
import app.brivel.app.REST_DONE
import app.brivel.app.restOverText as restOverTextOf
import app.brivel.app.importingText as importingTextOf
import app.brivel.app.importedText as importedTextOf
import app.brivel.sync.SYNC_BAD_CODE
import app.brivel.sync.SYNC_REJOIN_ACTION
import app.brivel.sync.SYNC_UNLINKED
import app.brivel.sync.SyncCode
import app.brivel.sync.Syncer
import app.brivel.sync.joining
import kotlinx.browser.window
import kotlin.js.Promise
import kotlinx.browser.sessionStorage
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.js.Date
import org.w3c.dom.Storage

private class WebStore(private val storage: Storage) : KeyValueStore {
    override fun read(key: String) = storage.getItem(key)
    override fun write(key: String, value: String?) = if (value == null) storage.removeItem(key) else storage.setItem(key, value)
}

// La fecha local del navegador; TimeZone.currentSystemDefault() en JS necesita la base de zonas horarias aparte
private fun browserToday() = Date().let { LocalDate(it.getFullYear(), it.getMonth() + 1, it.getDate()) }

/** Figura de un patrón como polilíneas: lo que dibuja la web en SVG (Figures.kt). */
internal fun figureLinesJson(pattern: String): String? = FIGURES[pattern]?.let { f ->
    fun lines(d: String) = JsonArray(polylines(d).map { l -> JsonArray(l.flatMap { (x, y) -> listOf(JsonPrimitive(x), JsonPrimitive(y)) }) })
    buildJsonObject {
        put("head", JsonArray(listOf(JsonPrimitive(f.headX), JsonPrimitive(f.headY))))
        put("body", lines(f.body))
        put("work", lines(f.work))
    }.toString()
}

@JsExport
/** `leer` y `escribir`: dónde guarda la web (web/src/almacen.ts, localStorage e IndexedDB). */
class WebApp(leer: (String) -> String?, escribir: (String, String?) -> Unit) {
    // La clave de intervals.icu no se queda en el navegador: sessionStorage se borra al cerrar la pestaña. Cifrarla no
    // serviría (la llave estaría en el mismo navegador); contra scripts ajenos protege la CSP de web/vite.config.ts
    private val local = object : KeyValueStore {
        override fun read(key: String) = leer(key)
        override fun write(key: String, value: String?) = escribir(key, value)
    }
    private val app = BrivelApp(local, WebStore(sessionStorage), ::browserToday).apply {
        // La hora local de una actividad, con el desfase que da el navegador para ese momento
        utcOffsetSeconds = { epoch -> -Date(epoch * 1000.0).getTimezoneOffset() * 60 }
        // El navegador no lee Health Connect ni Apple Salud: los datos del reloj y «Enviar al reloj» llegan por Garmin
        connectRoute = "/perfil/ajustes/garmin"
        connectEmpty = CONNECT_EMPTY_WEB
    }
    private val json = Json { encodeDefaults = true }

    /** El JSON de una pantalla, guardado como la pantalla misma (BrivelApp.cached): la web lo pide en cada pintado. */
    private inline fun <reified T> cachedJson(vararg key: Any?, crossinline value: () -> T): String =
        app.cached("json", *key) { json.encodeToString(value()) }

    /** Otra pestaña ha guardado cambios: se parte de ellos. */
    fun reload() = app.reload()

    // Lo que no se pudo leer (Rescue.kt)
    val rescueText: String? get() = app.rescueText
    val rescueTitle: String get() = RESCUE_TITLE
    val rescueSave: String get() = RESCUE_SAVE
    val rescueDiscard: String get() = RESCUE_DISCARD
    fun rescueJson(): String? = app.rescueJson()
    fun rescueFileName(): String = app.rescueFileName()
    fun forgetRescue() = app.forgetRescue()
    val needsOnboarding: Boolean get() = app.needsOnboarding

    val healthNotice: String get() = HEALTH_NOTICE

    /** La confirmación de borrar, la misma que en las apps; antes, la web desconecta Garmin con web/src/garmin.ts. */
    fun deleteAllText(): String = app.deleteAllText("navegador")
    fun exportFileName(): String = app.exportFileName()
    val deleteGarminFailed: String get() = DELETE_GARMIN_FAILED

    /** Como "Borrar todo de este móvil" en Perfil de las apps; deja de sincronizar (la web borra sus llaves). */
    fun deleteAll() {
        app.deleteAll()
        syncer = null
    }

    // ------------------------------------------------------------ sincronización (docs/SINCRONIZACION.md)

    private var syncer: Syncer? = null

    private fun syncerFor(keys: WebSyncKeys) =
        Syncer(app, local, keys.toSyncKeys(), WebTransport(window.location.origin + "/api/boveda", keys.bearer))

    // Activada = hay llaves. Si el estado local se perdió, la próxima sincronización se junta como la primera vez
    val syncActive: Boolean get() = syncer != null

    /** Activada con una política anterior a la vigente: en pausa hasta que se acepte la nueva (política, apartado 13). */
    val syncNeedsConsent: Boolean get() = syncer != null && !app.syncConsentCurrent
    val syncPolicyChanged: String get() = SYNC_POLICY_CHANGED

    /** El aviso de un 401 al sincronizar (P8): la web le pone la acción `syncRejoinAction`, que lleva a unirse con el código. */
    val syncUnlinkedText: String get() = SYNC_UNLINKED
    val syncRejoinAction: String get() = SYNC_REJOIN_ACTION
    fun acceptSyncPolicy() = app.recordSyncConsent()

    /** Al abrir la web: las llaves guardadas en IndexedDB (web/src/sync.ts). */
    fun useSync(keys: WebSyncKeys) {
        syncer = syncerFor(keys)
    }

    /** Código nuevo: sube los datos de aquí y devuelve el código (se enseña una vez) y las llaves (las guarda la web). */
    fun createSync(): Promise<WebSyncStart> = promise {
        val code = SyncCode.generate()
        val keys = webKeys(code.secret)
        syncerFor(keys).also { it.sync(create = true); syncer = it }
        app.recordSyncConsent()
        WebSyncStart(code.text, keys)
    }

    /** Unirse con el código de otro dispositivo: junta los datos de aquí con los de la copia. */
    fun joinSync(text: String): Promise<WebSyncKeys> = promise {
        val code = SyncCode.parse(text) ?: throw IllegalArgumentException(SYNC_BAD_CODE)
        val keys = webKeys(code.secret)
        joining { syncerFor(keys).also { it.sync(); syncer = it } }
        app.recordSyncConsent()
        keys
    }

    /** Devuelve el aviso si los dos dispositivos cambiaron lo mismo; null si no. */
    fun retireFromWatch(): Promise<Unit> = promise { app.retireFromWatch() }
    fun syncNow(): Promise<String?> = promise {
        if (syncNeedsConsent) return@promise null  // en pausa: la tarjeta pide aceptar la política nueva
        conflictMessage(checkNotNull(syncer) { "La sincronización no está activada" }.sync().conflicts)
    }

    /** Deja de sincronizar en este navegador; la copia del servidor se queda. */
    fun forgetSync() {
        syncer?.forget()
        syncer = null
        app.clearSyncConsent()
    }

    /** Borra la copia del servidor (RGPD art. 17); los datos de este navegador se quedan. */
    fun deleteSync(): Promise<Unit> = promise {
        checkNotNull(syncer) { "La sincronización no está activada" }.deleteRemote()
        syncer = null
    }

    fun todayJson(): String = cachedJson("today") { app.todayScreen() }
    // Widgets de Hoy (Widgets.kt): los de este navegador
    fun todayWidgetsJson(): String = json.encodeToString(app.todayWidgets())
    fun widgetChoicesJson(): String = json.encodeToString(app.widgetChoices())
    fun addWidget(key: String, wide: Boolean) = app.addWidget(key, wide)
    fun removeWidget(key: String) = app.removeWidget(key)
    fun setWidgetWide(key: String, wide: Boolean) = app.setWidgetWide(key, wide)
    fun moveWidget(key: String, to: Int) = app.moveWidget(key, to)
    fun widgetPositionAnnouncement(key: String, to: Int): String = app.widgetPositionAnnouncement(key, to)
    fun widgetPickedAnnouncement(key: String): String = app.widgetPickedAnnouncement(key)
    // Los cuatro de arriba en Progreso
    fun progressTilesJson(): String = json.encodeToString(app.progressTiles())
    fun tileChoicesJson(): String = json.encodeToString(app.tileChoices())
    fun setProgressTiles(keysJson: String) = app.setProgressTiles(Json.decodeFromString<List<String>>(keysJson))

    // Calendario y Progreso, como en las apps
    fun monthJson(year: Int, month: Int): String = cachedJson("month", year, month) { app.month(year, month) }
    fun calendarWeekJson(date: String): String = cachedJson("calendarWeek", date) { app.calendarWeek(date) }
    fun dayJson(date: String): String = cachedJson("day", date) { app.day(date) }
    fun progressJson(): String = cachedJson("progress") { app.progress() }
    fun planOverviewJson(): String? = app.planOverview()?.let { plan -> cachedJson("plan") { plan } }
    /** La línea de «El plan entero» sin calcular el plan (R3a P8): el mes no pide planOverviewJson. */
    fun planSubtitle(): String? = app.planSubtitle()
    /**
     * Deja calculado el Calendario de hoy (el mes, el día y la línea del plan) para cuando se abra: cuesta cientos de ms en
     * un móvil lento y se hace con la pantalla quieta, no con el toque. Un fallo aquí no debe cerrar nada.
     */
    fun warmCalendar() {
        runCatching { browserToday().let { monthJson(it.year, it.month.number); dayJson(it.toString()); calendarWeekJson(it.toString()); planSubtitle() } }
    }
    fun dateLabel(date: String): String = dateLabelCore(date)
    /** La fecha corta del pie de una gráfica: «6 oct». */
    fun chartDate(date: String): String = chartDateCore(date)
    /** La ventana de una gráfica y su resumen para el lector (Charts.kt): la web no filtra ni resume por su cuenta. */
    fun chartViewJson(metricJson: String, days: Int): String =
        json.encodeToString(chartView(json.decodeFromString(Metric.serializer(), metricJson), days))
    /** Los periodos de una gráfica con su nombre: 7/30/90, o 30/90/«Todo» en las medidas apuntadas a mano (R7 P8). */
    fun chartPeriodsJson(key: String): String = json.encodeToString(
        (if (key.startsWith("measure-")) MEASURE_DAYS else CHART_DAYS).map { listOf(it.toString(), chartPeriodLabel(it)) })
    /** Qué datos pide Brivel a intervals.icu y para qué, antes de conectar. */
    val intervalsAccess: String get() = INTERVALS_ACCESS

    // ------------------------------------------------------------ bienvenida y Perfil (en JSON, como las pantallas)

    private val read = Json { ignoreUnknownKeys = true }

    val hasProfile: Boolean get() = app.hasPlanProfile
    val noPlan: Boolean get() = app.data.goal?.kind == GoalKind.OWN
    fun startWithoutPlan(birthYear: Int?) = app.startWithoutPlan(birthYear)

    /** El perfil guardado o, en la bienvenida, el de partida. */
    fun profileJson(): String = json.encodeToString(app.data.profile ?: UserProfile())

    fun saveProfileJson(text: String) = app.saveProfile(read.decodeFromString<UserProfile>(text))

    /** La carrera principal del objetivo (RaceInfo en JSON); null si el objetivo no es una carrera. */
    fun mainRaceJson(): String? = app.data.goal?.takeIf { it.kind == GoalKind.RACE }?.race?.let { json.encodeToString(it) }
    /** Las carreras preparatorias (B o C) antes de la principal, como en las apps (2026-11-19). */
    fun otherRacesJson(): String = json.encodeToString(app.data.goal?.otherRaces ?: emptyList())
    fun addRace(raceJson: String) = app.addRace(read.decodeFromString<RaceInfo>(raceJson))
    fun removeRace(date: String) = app.removeRace(date)

    /** `kind`: RACE, FITNESS, STRENGTH o HEALTH; `raceJson`, solo para una carrera. Los errores llegan con su texto. */
    fun setGoal(kind: String, raceJson: String?) =
        app.setGoal(GoalKind.valueOf(kind), raceJson?.let { read.decodeFromString<RaceInfo>(it) })

    val goalLabel: String? get() = app.data.goal?.let { labelOf(it) }

    fun abandonGoal() = app.abandonGoal()
    fun exportJson(): String = app.exportJson()

    // Las mismas reglas que las apps (Texts.kt)
    fun toggleCardio(cardio: Array<String>, sport: String): Array<String> = toggleCardioCore(cardio.toList(), sport).toTypedArray()
    fun weekTime(daysJson: String): String = weekTimeText(read.decodeFromString<Map<String, Int>>(daysJson))
    fun ageOk(year: Int): Boolean = ageAllowedCore(year, browserToday().year)
    val pickableCardio: Array<String> get() = PICKABLE_CARDIO.toTypedArray()
    val maxDayMinutes: Int get() = MAX_DAY_MINUTES
    val minAge: Int get() = MIN_AGE

    fun sportLabel(sport: String): String = SPORT_LABEL[sport] ?: sport

    fun evidenceMeaning(tag: String): String = "${EVIDENCE_MEANING[tag]} Fuentes en la documentación del motor."

    // Acciones de Hoy, las mismas que en DayContent de Android; los errores llegan a la web como excepciones con su texto
    fun markDone(date: String, sport: String) = app.markDone(date, sport)
    fun unmarkDone(date: String, sport: String) = app.unmarkDone(date, sport)
    fun isMarkedDone(date: String, sport: String): Boolean = app.isMarkedDone(date, sport)

    // Deshacer (UX T2): antes de cada acción, forgetUndo; si después hay undoText, el aviso lleva «Deshacer» (web/src/Notice.tsx)
    val undoText: String? get() = app.undoText
    fun forgetUndo() = app.forgetUndo()
    fun undo(): String = app.undo()
    fun answerReadiness(sleep: Int, energy: Int, soreness: Int) = app.answerReadiness(sleep, energy, soreness)
    fun chooseAlternative(date: String, plannedSport: String, chosenSport: String) = app.chooseAlternative(date, plannedSport, chosenSport)
    fun clearChoice(date: String) = app.clearChoice(date)
    /** La hoja «Mover» (MoveSheet): cada día que queda de la semana, con «Mover aquí», «Intercambiar» o su motivo. */
    fun moveSheetJson(date: String, slot: String): String = json.encodeToString(app.moveSheet(date, slot))
    fun moveSession(date: String, slot: String, to: String) = app.moveSession(date, slot, to)
    fun canChangeDay(date: String): Boolean = app.canChangeDay(date)
    fun preferTrain(date: String) = app.changeDay(date, app.minutesToTrain(app.day(date)))
    fun cannotTrain(date: String) = app.changeDay(date, 0)

    /** La sesión de fuerza de ese día serie a serie (StrengthScreen), o null si ese día no tiene fuerza. */
    fun strengthJson(date: String): String? = app.strengthScreen(date)?.let { s -> cachedJson("strength", date) { s } }
    fun lastStrengthDate(): String? = app.lastStrengthDate()
    // Las figuras no cambian: cada lista de ejercicios las pide fila a fila en cada pintado (crítica de R10w a R3b C3)
    private val figures = HashMap<String, String?>()
    fun figureJson(pattern: String): String? = if (pattern in figures) figures[pattern] else figureLinesJson(pattern).also { figures[pattern] = it }

    // Rutinas propias (Routines.kt): la web las manda y las recibe en JSON
    fun routinesJson(): String = json.encodeToString(app.routines)
    fun saveRoutineJson(text: String): String = json.encodeToString(app.saveRoutine(read.decodeFromString<Routine>(text)))
    fun deleteRoutine(id: String) = app.deleteRoutine(id)
    // El editor de rutina (decisión 6 del director): su ruta en la web y lo escrito guardado en el núcleo a cada cambio
    fun routineToEditJson(id: String): String = json.encodeToString(app.routineToEdit(id))
    fun routineDraftsJson(): String = json.encodeToString(app.routineDraftList)
    fun saveRoutineDraftJson(text: String) = app.saveRoutineDraft(read.decodeFromString<Routine>(text))
    fun discardRoutineDraft(id: String) = app.discardRoutineDraft(id)
    fun routineDayNotesJson(text: String): String = json.encodeToString(app.routineDayNotes(read.decodeFromString<Routine>(text)))
    fun customExercisesJson(): String = json.encodeToString(app.customExercises)
    fun saveCustomExerciseJson(text: String): String = json.encodeToString(app.saveCustomExercise(read.decodeFromString<CustomExercise>(text)))
    fun deleteCustomExercise(name: String) = app.deleteCustomExercise(name)

    // Biblioteca de ejercicios (Library.kt)
    fun libraryJson(query: String, pattern: String?, equipment: String?): String = json.encodeToString(app.library(query, pattern, equipment))
    fun exerciseCardJson(name: String): String? = app.exerciseCard(name)?.let { json.encodeToString(it) }
    fun exerciseFigureJson(name: String): String? = app.exerciseFigure(name)?.let { json.encodeToString(it) }
    fun swapOptionsJson(name: String): String = json.encodeToString(app.swapOptions(name))
    fun patternLabelsJson(): String = json.encodeToString(PATTERN_LABEL)
    fun equipmentJson(): String = json.encodeToString(EQUIPMENT)
    fun zonesJson(): String = json.encodeToString(ZONES)
    fun libraryByZoneJson(query: String, zone: String?, equipment: String?, mine: Boolean): String =
        json.encodeToString(app.libraryByZone(query, zone, equipment, mine))
    fun myEquipmentJson(): String = json.encodeToString(app.equipment)
    fun setEquipmentJson(text: String) = app.setEquipment(read.decodeFromString<List<String>>(text))
    fun swapExercise(date: String, current: String, replacement: String) = app.swapExercise(date, current, replacement)

    /** Apunta o corrige una serie; `weight` vacío: con tu peso corporal; `rir` null: sin apuntar la reserva; `kind`: SET_KINDS o null. */
    fun logSet(date: String, exercise: String, set: Int, weight: String, reps: Int, rir: Int?, kind: String?) =
        app.logSet(date, exercise, set, weight.replace(',', '.').toDoubleOrNull(), reps, rir, kind)
    fun setKindsJson(): String = json.encodeToString(SET_KINDS)
    fun nextSetJson(date: String, current: Int): String? = app.nextSet(date, current)?.let { json.encodeToString(it) }
    fun exerciseHistoryJson(name: String): String = json.encodeToString(app.exerciseHistory(name))
    val historyEmpty: String get() = HISTORY_EMPTY
    /** «Tus ejercicios» (MyExercise): los que has apuntado, del más reciente al más antiguo. */
    fun myExercisesJson(): String = cachedJson("myExercises") { app.myExercises() }

    // «Serie hecha», el descanso y dónde seguir (Rest.kt, UX T4): lo mismo que en las apps, guardado en este navegador
    /** Una serie nueva; `weight` vacío: con tu peso corporal. Empieza el descanso si toca y se deshace con «Deshacer». */
    fun setDone(date: String, exercise: String, set: Int, weight: String, reps: Int, kind: String?) =
        app.setDone(date, exercise, set, weight.replace(',', '.').toDoubleOrNull(), reps, kind)
    fun deleteSet(date: String, exercise: String, set: Int) = app.deleteSet(date, exercise, set)
    /** El descanso de esa sesión (RestState), en marcha o acabado hace poco; null sin él. */
    fun restJson(date: String): String? = app.rest(date)?.let { json.encodeToString(it) }
    fun adjustRest(seconds: Int) = app.adjustRest(seconds)
    fun skipRest() = app.skipRest()
    val restDone: String get() = REST_DONE
    fun restOverText(secondsAgo: Int): String? = restOverTextOf(secondsAgo)
    fun resumeSetJson(date: String): String? = app.resumeSet(date)?.let { json.encodeToString(it) }
    // Entrenar ahora o apuntarla después (StrengthFlow.kt)
    fun strengthButtonsJson(date: String): String = json.encodeToString(app.strengthButtons(date))
    fun strengthHalfText(date: String): String? = app.strengthHalf(date)?.endText
    fun strengthCount(date: String): String? = app.strengthHalf(date)?.count
    val strengthHalfTitle: String get() = STRENGTH_HALF_TITLE
    val strengthHalfNote: String get() = STRENGTH_HALF_NOTE
    val strengthFinish: String get() = STRENGTH_FINISH
    val strengthEndTitle: String get() = STRENGTH_END_TITLE
    val strengthEndSave: String get() = STRENGTH_END_SAVE
    val strengthEndLater: String get() = STRENGTH_END_LATER
    val strengthEndBack: String get() = STRENGTH_END_BACK
    val strengthAfterTitle: String get() = STRENGTH_AFTER_TITLE
    val strengthAfterNote: String get() = STRENGTH_AFTER_NOTE
    val strengthAfterSave: String get() = STRENGTH_AFTER_SAVE
    val strengthAfterSaveEdited: String get() = STRENGTH_AFTER_SAVE_EDITED
    fun beginTraining(date: String) = app.beginTraining(date)
    fun pauseTraining() = app.pauseTraining()
    fun trainingText(date: String): String? = app.trainingText(date)
    fun finishTraining(date: String) = app.finishTraining(date)
    fun strengthDoneRowsJson(date: String): String = json.encodeToString(app.strengthDoneRows(date))
    fun doneRowText(row: String): String = doneRowTextOf(read.decodeFromString(row))
    fun saveStrengthDone(date: String, rows: String) = app.saveStrengthDone(date, read.decodeFromString<List<DoneRow>>(rows))
    fun plates(weight: String): String? = weight.replace(',', '.').toDoubleOrNull()?.let { app.plates(it) }

    // Fuerza sin rutina (BrivelApp; decisión 3 de Gabriel, 2026-12-09): la fuerza de hoy la monta el usuario
    fun workoutTodayJson(): String? = app.workoutToday?.let { json.encodeToString(it) }
    /** La píldora de fuerza de Entrenar y lo que abre (R3b C1): la fuerza de hoy, o una sin rutina. Devuelve la fecha. */
    val trainStrengthAction: String get() = app.trainStrengthAction
    fun openTrainStrength(): String = app.openTrainStrength()
    val noRoutineNote: String? get() = app.noRoutineNote
    val noRoutineAction: String get() = NO_ROUTINE_ACTION
    val noRoutineToday: String get() = NO_ROUTINE_TODAY
    val todayStrengthStart: String get() = TODAY_STRENGTH_START
    fun startWorkout(routineId: String?): String = app.startWorkout(routineId).date
    fun addWorkoutExercise(name: String) = app.addWorkoutExercise(name)
    fun removeWorkoutExercise(name: String) = app.removeWorkoutExercise(name)
    fun changeWorkoutSets(name: String, delta: Int) = app.changeWorkoutSets(name, delta)
    fun linkWorkoutExercise(name: String, linked: Boolean) = app.linkWorkoutExercise(name, linked)
    fun discardWorkout() = app.discardWorkout()
    fun closeStrength() = app.closeStrength()

    // Sesiones propias de resistencia (OwnSessions.kt): la web las manda y las recibe en JSON
    fun ownSessionsJson(): String = json.encodeToString(app.ownSessions)
    fun saveOwnSessionJson(text: String): String = json.encodeToString(app.saveOwnSession(read.decodeFromString<OwnSession>(text)))
    fun deleteOwnSession(id: String) = app.deleteOwnSession(id)
    fun doOwnSessionToday(id: String) = app.doOwnSessionToday(id)
    fun unscheduleOwnSession(id: String, date: String) = app.unscheduleOwnSession(id, date)
    fun ownSportsJson(): String = json.encodeToString(OWN_SPORTS)
    fun ownZonesJson(): String = json.encodeToString(OWN_ZONES.map { (k, label) -> listOf(k, label) })

    // Actividades propias (Activities.kt): en la web se importan de un archivo FIT; grabar con el GPS es de las apps
    fun activitiesJson(): String = cachedJson("activities") { app.activities() }
    fun activityJson(id: String): String? = app.activity(id)?.let { json.encodeToString(it) }
    val maxImportBytes: Int get() = MAX_IMPORT_BYTES
    val importTooBig: String get() = IMPORT_TOO_BIG
    fun importFit(bytes: ByteArray): String = app.importFit(bytes)
    fun importingText(n: Int, of: Int): String = importingTextOf(n, of)
    fun importedText(count: Int): String = importedTextOf(count)
    fun deleteActivity(id: String) = app.deleteActivity(id)

    // Material (Gear.kt): zapatillas y bicis con sus kilómetros
    fun gearJson(): String = cachedJson("gear") { app.gear() }
    fun gearSportsJson(): String = json.encodeToString(GEAR_LABEL.map { (k, label) -> listOf(k, label) })
    fun saveGear(id: String?, name: String, sport: String, since: String, startKm: String, limitKm: String) {
        fun km(text: String) = text.trim().replace(',', '.').let { if (it.isEmpty()) null else it.toDoubleOrNull() ?: throw IllegalArgumentException("Escribe los kilómetros con números") }
        app.saveGear(id, name, sport, since, km(startKm) ?: 0.0, km(limitKm))
    }
    fun useGear(id: String) = app.useGear(id)
    fun retireGear(id: String) = app.retireGear(id)
    fun deleteGear(id: String) = app.deleteGear(id)
    fun moveGearUse(activity: String, gearId: String) = app.moveGearUse(activity, gearId)

    // Medidas corporales (Training.kt): [clave, nombre, unidad]
    fun measuresJson(): String = json.encodeToString(MEASURES.map { (k, m) -> listOf(k, m.label, m.unit, m.rangeText) })
    /** Las dos etiquetas del resultado de un test (TEST_FIELDS): [dato principal, pulso o null]. */
    fun testFields(kind: String): Array<String?> = TEST_FIELDS.getValue(kind).let { arrayOf(it.first, it.second) }
    fun saveTestResult(date: String, kind: String, main: String, hr: String?) = app.saveTestResult(date, kind, main, hr)
    val efforts: Array<String> get() = EFFORTS.toTypedArray()
    fun effortLabel(effort: String): String = EFFORT_LABEL.getValue(effort)
    fun rateRun(id: String, effort: String): String = app.rateRun(id, effort)

    private fun measureValue(value: String) = value.replace(',', '.').toDoubleOrNull()
    fun logMeasure(kind: String, value: String) = app.logMeasure(kind, measureValue(value) ?: Double.NaN)  // NaN: el núcleo dice «Escribe un número»

    /** Por qué no vale la medida (el rango, del núcleo), o null si vale: el error va junto al campo, no en un aviso. */
    fun measureError(kind: String, value: String): String? =
        MEASURES[kind]?.let { it.error(measureValue(value)) } ?: if (kind in MEASURES) null else UNEXPECTED_TEXT
    fun deleteMeasure(date: String, kind: String) = app.deleteMeasure(date, kind)

    // intervals.icu por OAuth con PKCE desde el navegador (cliente público, sin secreto); vuelve a brivel.app/intervals.
    // El token, en sessionStorage como el resto de secretos: al cerrar la pestaña hay que volver a conectar
    val intervalsAthlete: String? get() = app.linkedAthlete
    fun startIntervals(): Promise<String> = promise { app.startIntervals(window.location.origin + "/intervals") }
    fun finishIntervals(callback: String): Promise<Unit> = promise { app.finishIntervals(callback) }
    fun syncIntervals(): Promise<Unit> = promise { app.sync() }
    fun disconnectIntervals(): Promise<Unit> = promise { app.disconnectIntervals() }

    // Garmin Connect: la web descifra cada envío del relevo con su clave (IndexedDB) y lo entrega aquí ya en claro
    fun importGarmin(delivery: String) = app.importGarmin(delivery)
    fun clearGarmin() = app.clearGarmin()
    fun garminSyncedAt(): String? = app.garminSyncedAt()
    val garminConnected: Boolean get() = app.garminConnected
    val garminNeedsConsent: Boolean get() = app.garminNeedsConsent
    val garminPausedTitle: String get() = GARMIN_PAUSED_TITLE
    val garminPolicyChanged: String get() = GARMIN_POLICY_CHANGED
    val garminAcceptText: String get() = GARMIN_ACCEPT
    fun acceptGarminPolicy() = app.acceptGarminPolicy()
    fun garminLinkJson(): String? = app.garminLinkJson()

    /** Las sesiones de hoy (o la de ese deporte) para «Enviar al reloj», en JSON; lanza un error si no hay ninguna. */
    fun watchWorkoutsJson(sport: String?): String = json.encodeToString(app.watchWorkouts(sport))

    // «¿Tienes reloj?» en Hoy (decisión 7): una sola invitación, que se cierra para siempre en este navegador
    val connectInvite: Boolean get() = app.connectInvite
    fun closeConnectInvite() = app.closeConnectInvite()
    val connectTitle: String get() = CONNECT_TITLE
    val connectText: String get() = CONNECT_TEXT
    val connectLine: String get() = CONNECT_LINE
    val connectAction: String get() = CONNECT_ACTION
    // «Editar Hoy» (Widgets.kt)
    val editTodayEnter: String get() = EDIT_TODAY_ENTER
    val editTodayDone: String get() = EDIT_TODAY_DONE
    val editTodayOpened: String get() = EDIT_TODAY_OPENED
    val editTodayClosed: String get() = EDIT_TODAY_CLOSED
    val widgetRemove: String get() = WIDGET_REMOVE
    val widgetMoveCancelled: String get() = WIDGET_MOVE_CANCELLED
    val connectRoute: String get() = app.connectRoute
    val emptyRoutines: String get() = EMPTY_ROUTINES
    val emptySessions: String get() = EMPTY_SESSIONS
    val emptyGear: String get() = EMPTY_GEAR
    val emptyRecords: String get() = EMPTY_RECORDS
    val emptyWebHealth: String get() = EMPTY_WEB_HEALTH
    val watchSentText: String get() = app.watchSentText
    // Errores en llano (T7.3): la web solo pinta; los fetch propios fallan con TypeError, que aquí es «sin conexión»
    val garminDownText: String get() = GARMIN_DOWN
    val garminSlowText: String get() = GARMIN_SLOW
    val garminExpiredText: String get() = GARMIN_EXPIRED
    val garminUnlinkedText: String get() = GARMIN_UNLINKED
    val garminNewerText: String get() = GARMIN_NEWER
    val garminNotLinkedText: String get() = GARMIN_NOT_LINKED
    /** `action`: sync, intervals, garmin, watch, import; sin acción, el texto de lo imprevisto. */
    fun errorText(e: dynamic, action: String?): String {
        val failed = FailedAction.entries.firstOrNull { it.name.lowercase() == action }
        return when {
            e == null -> failed?.text ?: UNEXPECTED_TEXT
            e.name == "TypeError" -> NETWORK_TEXT
            e.name != "Error" && e is Throwable -> userMessage(e, failed)  // los de Kotlin; un Error de JS ya trae su texto
            else -> (e.message as? String)?.takeIf { it.isNotBlank() } ?: failed?.text ?: UNEXPECTED_TEXT
        }
    }
    fun setGarminLink(privateKey: String, publicKey: String, token: String) = app.setGarminLink(privateKey, publicKey, token)
    fun clearGarminLink() = app.clearGarminLink()
}

/** El código, para enseñarlo una sola vez, y las llaves, para guardarlas en IndexedDB. */
@JsExport
class WebSyncStart(val code: String, val keys: WebSyncKeys)
