package app.brivel.android

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.printToLog
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.KeyValueStore
import app.brivel.app.REST_DONE
import app.brivel.app.Routine
import app.brivel.app.RoutineExercise
import app.brivel.app.UserProfile
import app.brivel.app.dateLabel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// UX T4 «Entrenar» en Android (t4-especificacion.md §2 y §6), como web/e2e/entrenar.spec.ts: el descanso del núcleo
// (sobrevive a girar y a que el sistema cierre la app, con su notificación fuera de ella), «Deshacer» en «Serie hecha» y
// «Saltar», terminar una grabación en dos pasos, el editor de rutina modal con su borrador, importar varios archivos, tu
// historial delante y Hoy con la fuerza a medias. Lunes 16 de noviembre de 2026: hoy tocan carrera y fuerza. La hora del
// núcleo va con el reloj de la prueba (mainClock), para que el descanso corra cuando la prueba lo dice. Las capturas, en
// build/verificacion/entrenar/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class EntrenarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val hoy = "2026-11-16"
    // La hora de verdad al empezar: el receptor de la notificación abre su propio núcleo, con el reloj del sistema
    private val inicio = System.currentTimeMillis()
    private val contexto get() = RuntimeEnvironment.getApplication()

    private fun cuenta(store: KeyValueStore = Memoria(), conPlan: Boolean = true) =
        BrivelApp(store, Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            if (conPlan) {
                saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                    days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
                setGoal(GoalKind.FITNESS)
            }
            nowMillis = { inicio + rule.mainClock.currentTime }
        }

    private var actual by mutableStateOf<BrivelApp?>(null)

    /** Root con `app`; al cambiar `actual`, otro Root sin nada guardado: como abrir la app después de que el sistema la cierre. */
    private fun abrir(app: BrivelApp) = StateRestorationTester(rule).apply {
        actual = app
        setContent { BrivelTheme { actual?.let { a -> key(a) { Root(a) } } } }
        rule.waitForIdle()
    }

    private fun tocar(texto: String) {
        val nodo = rule.onAllNodesWithText(texto).onFirst()
        runCatching { nodo.performScrollTo() }  // fuera de una lista con desplazamiento ya está a la vista
        nodo.performClick()
        rule.waitForIdle()
    }
    private fun pestana(nombre: String) {
        rule.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.waitForIdle()
    }
    private fun existe(texto: String) = rule.onAllNodesWithText(texto).onFirst().assertExists()
    private fun cuantos(texto: String) = rule.onAllNodesWithText(texto).fetchSemanticsNodes().size
    private fun aviso(texto: String) = rule.onNodeWithText(texto).assertIsDisplayed()
    private fun aviso(texto: Regex) = rule.onNode(SemanticsMatcher("texto ~ $texto") { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { texto.matches(it.text) }
    }).assertIsDisplayed()
    private fun pasan(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun atras() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }
    private fun captura(nombre: String) {
        rule.waitForIdle()
        val ruta = File(File("build/verificacion/entrenar").apply { mkdirs() }, "$nombre.png").path
        if (rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().size > 1) captureScreenRoboImage(ruta)
        else rule.onRoot().captureRoboImage(ruta)
    }
    /** «1:30»: lo que queda del descanso, como lo pinta la sesión. */
    private fun BrivelApp.queda(): String {
        val s = ((rest(hoy)!!.endsAt - nowMillis() + 999) / 1000).toInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    /** Hoy › «Entrenar ahora»: la sesión de fuerza de hoy, en su primera serie. Devuelve su primer ejercicio. */
    private fun empezar(app: BrivelApp): String {
        tocar("Entrenar ahora")
        return app.strengthScreen(hoy)!!.exercises.first().also { assertTrue(it.restSeconds > 0, "el primero descansa entre series") }.name
    }

    // ---------------------------------------------------------------- el descanso y «Deshacer» (§2.1, criterios 1 a 4)

    @Test fun serieHechaSeDeshaceYVuelveALaSerieSinDescanso() {
        val app = cuenta()
        abrir(app)
        val ej = empezar(app)
        val series = app.strengthScreen(hoy)!!.exercises.first().sets
        captura("fuerza-serie")  // la serie a un metro, en un móvil normal (decisión 1 de Gabriel)
        tocar("Serie hecha")
        aviso("$ej: serie 1 apuntada")
        existe("Saltar")
        assertNotNull(app.rest(hoy))
        captura("descanso")
        tocar("Deshacer")
        aviso("Deshecho")
        rule.onNodeWithText("Serie 1 de $series", substring = true).assertIsDisplayed()
        assertEquals(0, cuantos("Saltar"))
        assertNull(app.rest(hoy))
        assertTrue(app.strengthScreen(hoy)!!.exercises.first().done.isEmpty())
    }

    @Test fun saltarSeDeshaceConLoQueLeQuede() {
        val app = cuenta()
        abrir(app)
        empezar(app)
        tocar("Serie hecha")
        pasan(20_000)
        val antes = app.rest(hoy)
        tocar("Saltar")
        aviso("Descanso: saltado")
        assertEquals(0, cuantos("Saltar"))
        tocar("Deshacer")
        existe("Saltar")  // el descanso otra vez, con lo que le quedaba
        assertEquals(antes, app.rest(hoy))
        existe(app.queda())
    }

    @Test fun borrarLaSerieEsElCaminoFijoEnElDescansoYDesdeLaTabla() {
        val app = cuenta()
        abrir(app)
        val ej = empezar(app)
        tocar("Serie hecha")
        tocar("Borrar la serie")  // en la tarjeta de la serie apuntada, sin límite de tiempo
        aviso("$ej: serie 1 borrada")
        assertNull(app.rest(hoy))
        assertTrue(app.strengthScreen(hoy)!!.exercises.first().done.isEmpty())
        rule.onNodeWithText("Serie 1 de", substring = true).assertIsDisplayed()

        // Desde la tabla: la serie hecha se abre con «Guardar cambio» y, debajo, «Borrar la serie»
        tocar("Serie hecha")
        tocar("Saltar")
        pasan(11_000)  // sin el aviso de «Saltar»: encima de la barra de acción, tapa el final del desplazamiento
        tocar("Sesión")
        rule.onAllNodesWithContentDescription("Serie 1").onFirst().performScrollTo().performClick()
        rule.waitForIdle()
        existe("Guardar cambio")
        captura("serie-hecha-borrar")
        tocar("Borrar la serie")
        aviso("$ej: serie 1 borrada")
        assertTrue(app.strengthScreen(hoy)!!.exercises.first().done.isEmpty())
    }

    @Test fun elDescansoSobreviveAGirarYAQueElSistemaCierreLaApp() {
        val store = Memoria()
        val app = cuenta(store)
        val tester = abrir(app)
        empezar(app)
        tocar("Serie hecha")
        pasan(20_000)
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        existe("Saltar")
        existe(app.queda())

        // Matar el proceso: otro núcleo sobre el mismo almacén y Root sin nada guardado. Se abre la sesión, en el descanso
        pasan(10_000)
        val otra = cuenta(store, conPlan = false)
        actual = otra
        rule.waitForIdle()
        existe("Saltar")
        existe(otra.queda())
        assertEquals(app.rest(hoy), otra.rest(hoy))

        // Pasado el final, la serie siguiente con «Descanso terminado hace…» y el aviso
        pasan(otra.rest(hoy)!!.endsAt - otra.nowMillis() + 100)
        aviso(REST_DONE)
        pasan(40_000)
        existe("$REST_DONE hace 0:40")
        assertEquals(0, cuantos("Saltar"))
    }

    @Test fun laCuentaAtrasNoRepintaLaSesionEntera() {
        val app = cuenta()
        abrir(app)
        empezar(app)
        tocar("Serie hecha")
        pasan(1_000)
        val antes = strengthPaints
        val ahora = app.queda()
        pasan(10_000)
        existe(app.queda())  // la cuenta atrás sigue
        assertTrue(ahora != app.queda())
        // Antes: la sesión entera, cada 250 ms (40 veces en 10 s). Ahora solo el anillo, una vez por segundo
        assertTrue(strengthPaints - antes <= 2, "la sesión se ha pintado ${strengthPaints - antes} veces en 10 s")
    }

    // ---------------------------------------------------------------- fuera de la app (§2.2, criterio 5)

    @Test fun fueraDeLaAppLaCuentaAtrasEnUnaNotificacionConMasQuinceYSaltar() {
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val app = cuenta(PrefsStore(contexto))  // el receptor abre el núcleo con los almacenes de siempre
        abrir(app)
        val ej = empezar(app)
        tocar("Serie hecha")
        // Sin alarma exacta, el descanso ofrece pedirla
        existe("Sin este permiso, el aviso de fin de descanso puede llegar algo tarde si sales de la app.")  // el porqué, antes del permiso
        tocar("Avisarme justo al acabar")
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, shadowOf(rule.activity).nextStartedActivity.action)
        assertEquals(0, cuantos("Avisarme justo al acabar"))

        val rest = app.rest(hoy)!!
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)  // sale de la app
        val avisos = shadowOf(contexto.getSystemService(NotificationManager::class.java))
        val n = avisos.allNotifications.single { it.channelId == "rest-live" }
        val sigue = app.resumeSet(hoy)!!  // la serie que toca después (el núcleo alterna las superseries)
        assertEquals(NotificationManager.IMPORTANCE_LOW, contexto.getSystemService(NotificationManager::class.java).getNotificationChannel("rest-live").importance)
        assertEquals(rest.endsAt, n.`when`)
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Descanso", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Después: ${app.strengthScreen(hoy)!!.exercises[sigue.exercise].name} · serie ${sigue.set}", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(listOf("+15 s", "Saltar"), n.actions.map { it.title.toString() })
        // Tocarla abre la sesión de ese día
        assertEquals(Uri.parse("brivel://entrenar/fuerza/$hoy"), shadowOf(n.contentIntent).savedIntent.data)

        // El aviso del final, a su hora: «Descanso terminado»
        val alarma = shadowOf(contexto.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .single { shadowOf(it.operation).savedIntent.component?.className == RestReceiver::class.java.name }
        assertEquals(rest.endsAt, alarma.triggerAtMs)
        val alarmaIntent = Intent(shadowOf(alarma.operation).savedIntent)  // copia: «Saltar» cancela y repisa los extras del original

        // «+15 s» desde la notificación: el núcleo lo apunta y la cuenta atrás se repinta
        RestReceiver().onReceive(contexto, shadowOf(n.actions[0].actionIntent).savedIntent)
        assertTrue(core(contexto).rest(hoy)!!.endsAt > rest.endsAt)
        // «Saltar» desde la notificación: el descanso se olvida y la notificación se va
        val otra = avisos.allNotifications.single { it.channelId == "rest-live" }
        RestReceiver().onReceive(contexto, shadowOf(otra.actions[1].actionIntent).savedIntent)
        assertNull(app.rest(hoy))
        assertTrue(avisos.allNotifications.none { it.channelId == "rest-live" })

        // Al volver, nada que quitar; y el aviso de fin (de una alarma anterior) dice «Descanso terminado»
        RestReceiver().onReceive(contexto, alarmaIntent)
        assertEquals(REST_DONE, avisos.allNotifications.single().extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        // Con la serie que viene, del núcleo (R8 §P10); sin ella (una alarma sin extras), el empujón
        val ejercicio = app.strengthScreen(hoy)!!.exercises[sigue.exercise].name
        assertEquals("Siguiente: serie ${sigue.set} de $ejercicio", avisos.allNotifications.single().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        RestReceiver().onReceive(contexto, Intent(contexto, RestReceiver::class.java))
        assertEquals("A por la siguiente serie.", avisos.allNotifications.single().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertTrue(avisos.allNotifications.isEmpty())
    }

    @Test fun laNotificacionAbreLaSesionDeEseDia() {
        val app = cuenta()
        rule.setContent { BrivelTheme { Root(app, opening = Opening("entrenar/fuerza/$hoy")) } }
        rule.waitForIdle()
        existe("Serie hecha")
    }

    // ---------------------------------------------------------------- Hoy con la fuerza a medias (§2.7, criterio 6)

    @Test fun hoyDiceSeguirConLaFuerzaAMediasYSinHecha() {
        val app = cuenta()
        val ex = app.strengthScreen(hoy)!!.exercises
        app.logSet(hoy, ex.first().name, 1, 40.0, 10, null)
        abrir(app)
        existe("Fuerza a medias")
        existe("1 de ${ex.sumOf { it.sets }} series")
        assertEquals(0, cuantos("Hecha"))
        assertEquals(0, cuantos("Entrenar ahora"))
        captura("fuerza-a-medias")
        tocar("Darla por terminada")
        existe("Fuerza guardada: 1 serie")
        assertTrue("strength" in app.day(hoy).doneSports)
    }

    @Test fun terminarAMediasPreguntaYSeguirMasTardeLoDejaEnHoy() {
        val app = cuenta()
        abrir(app)
        empezar(app)
        existe("Entrenando · 0 min")
        tocar("Serie hecha")
        tocar("Terminar")
        existe("¿Terminas aquí?")
        assertEquals(0, cuantos("Deshacer"))  // el aviso de la serie no tapa la hoja
        captura("fuerza-terminar")
        tocar("Seguir más tarde")
        existe("Fuerza a medias")
        assertNull(app.trainingText(hoy))
        tocar("Seguir")
        tocar("Terminar")
        tocar("Terminar y guardar")
        assertTrue("strength" in app.day(hoy).doneSports)
        existe("Deshacer")
    }

    @Test fun yaLaHeHechoGuardaLaListaSinDescanso() {
        val app = cuenta()
        abrir(app)
        tocar("Ya la he hecho")
        captura("fuerza-ya-hecha")
        tocar("Guardar tal cual")
        assertTrue("strength" in app.day(hoy).doneSports)
        assertNull(app.rest(hoy))
        existe("Ver las series")
    }

    // ------------------------------------------- la fuerza sin rutina: un nombre y la del plan primero (decisión 3, R3b C1)

    @Test fun entrenarAbreLaDelPlanYDejaEntrenarSinRutinaDebajo() {
        val app = cuenta()
        abrir(app)
        pestana("Entrenar")
        existe("Empezar la fuerza de hoy")
        existe("Sustituye a la fuerza de hoy hasta que la descartes.")
        captura("entrenar-dia-de-fuerza")
        tocar("Entrenar sin rutina")
        existe("Fuerza sin rutina")  // el título de la sesión
        assertEquals("Fuerza sin rutina", app.workoutToday?.name)
        assertEquals(0, cuantos("Entreno libre"))
    }

    // ---------------------------------------------------------------- el editor de rutina, modal (§2.3, criterio 7)

    @Test fun elEditorDeRutinaEsModalYGuardaLoEscrito() {
        val store = Memoria()
        val app = cuenta(store).apply {
            saveRoutine(Routine("", "Pierna", listOf(RoutineExercise("Sentadilla frontal con barra", 3, 8, 12)), listOf("MON"), since = ""))
        }
        val tester = abrir(app)
        pestana("Entrenar"); tocar("Rutinas de fuerza"); tocar("Nueva rutina")
        // Modal: sin pestañas, que borrarían lo escrito al cambiar de una a otra
        assertEquals(0, rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size)
        existe("Añade los ejercicios: puedes elegir varios a la vez.")
        rule.onNode(hasSetTextAction() and hasText("Nombre")).performTextInput("Torso")
        tocar("L")
        val nota = "El lunes era de «Pierna»: al guardar, pasa a «Torso»."
        existe(nota)
        captura("editor")

        // Girar: sigue lo escrito (el borrador está en el núcleo)
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        existe("Torso")
        existe(nota)

        // «Añadir ejercicios»: varios a la vez, con casillas
        tocar("Añadir ejercicios")
        rule.onNodeWithText("Añadir").assertIsNotEnabled()
        val dos = app.libraryByZone("", null, null, false).take(2).map { it.name }
        dos.forEach { tocar(it) }
        captura("editor-anadir")
        rule.onNodeWithText("Añadir 2").assertIsEnabled()
        tocar("Añadir 2")
        dos.forEach { existe(it) }

        // Atrás con cambios pregunta; «Seguir editando» lo deja como estaba
        atras()
        existe("¿Descartar los cambios?")
        tocar("Seguir editando")
        existe("Torso")

        // Si el sistema cierra la app, el borrador sigue en Rutinas y se retoma
        actual = cuenta(store, conPlan = false)
        rule.waitForIdle()
        pestana("Entrenar"); tocar("Rutinas de fuerza")
        existe("Torso · borrador sin guardar")
        existe("Pierna · 1 ejercicio · lunes")
        tocar("Torso · borrador sin guardar")
        dos.forEach { existe(it) }
        tocar("Guardar")
        aviso("Rutina guardada")
        val guardadas = actual!!.routines
        assertEquals(listOf("MON"), guardadas.single { it.name == "Torso" }.days)
        assertEquals(emptyList(), guardadas.single { it.name == "Pierna" }.days)
        assertEquals(emptyList(), actual!!.routineDraftList)
        assertEquals(0, cuantos("borrador sin guardar"))
    }

    @Test fun cancelarSinCambiosCierraYConCambiosPregunta() {
        val app = cuenta()
        abrir(app)
        pestana("Entrenar"); tocar("Rutinas de fuerza"); tocar("Nueva rutina")
        tocar("Cancelar")
        existe("Nueva rutina")  // de vuelta en Rutinas, sin preguntar
        assertEquals(0, cuantos("¿Descartar los cambios?"))
        tocar("Nueva rutina")
        rule.onNode(hasSetTextAction() and hasText("Nombre")).performTextInput("Torso")
        tocar("Cancelar")
        tocar("Descartar")
        assertEquals(emptyList(), app.routineDraftList)
        assertEquals(0, cuantos("Torso"))
    }

    // ---------------------------------------------------------------- importar varios (§2.4, criterio 8)

    @Test fun importarDosArchivosConUnoRotoDiceLosDosResultadosSinAbrirNinguno() {
        val bueno = Uri.parse("content://pruebas/rodaje.gpx")
        val roto = Uri.parse("content://pruebas/roto.fit")
        shadowOf(rule.activity.contentResolver).registerInputStream(bueno, ByteArrayInputStream(GPX.toByteArray()))
        shadowOf(rule.activity.contentResolver).registerInputStream(roto, ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        // El selector del sistema devuelve los dos archivos
        val registro = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(requestCode, listOf(bueno, roto))
            }
        }
        val dueno = object : ActivityResultRegistryOwner { override val activityResultRegistry = registro }
        val app = cuenta()
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides dueno) { BrivelTheme { Root(app) } } }
        pestana("Entrenar"); tocar("Actividades")
        tocar("Importar archivos FIT, GPX o TCX")
        runCatching { rule.waitUntil(10_000) { app.activities().isNotEmpty() && cuantos("Importar archivos FIT, GPX o TCX") == 1 } }
            .onFailure {
                println("IMPORTAR " + rule.onAllNodes(SemanticsMatcher("t") { n -> n.config.getOrNull(SemanticsProperties.Text) != null }, true).fetchSemanticsNodes().flatMap { n -> n.config[SemanticsProperties.Text].map { t -> t.text } })
                throw it
            }
        rule.waitForIdle()
        aviso(Regex("^Actividad importada\\. roto\\.fit: .+$"))
        assertEquals(1, app.activities().size)
        existe(app.activities().single().title)  // en la lista, sin abrir su ficha
        assertEquals(1, rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().size)
    }

    // ---------------------------------------------------------------- grabar en dos pasos (§2.6, criterio 9)

    @Test fun grabarSeTerminaEnDosPasos() {
        val app = cuenta()
        val t0 = System.currentTimeMillis() / 1000 - 120
        app.startRecording("running", t0)
        for (t in 0..60) app.recordPoint(t0 + t, 38.5 + t * 4 / 111195.0, -0.1, 50.0, 8.0)
        abrir(app)
        pestana("Entrenar"); tocar("Grabar con GPS")
        existe("Pausar")
        assertEquals(0, cuantos("Terminar y guardar"))
        assertEquals(0, cuantos("Terminar"))
        tocar("Pausar")
        existe("Seguir")
        captura("grabar-en-pausa")
        tocar("Terminar y guardar")
        aviso("Actividad guardada")
        assertEquals(0, cuantos("Deshacer"))  // nunca con «Deshacer» (decisión 5)
        assertEquals(1, app.activities().size)
        assertNull(app.recordingView(t0 + 200))
    }

    // ---------------------------------------------------------------- tu historial delante (§2.5)

    @Test fun laBibliotecaPoneTusEjerciciosArribaYLaFichaTuHistorialDelante() {
        val app = cuenta()
        val ej = app.strengthScreen(hoy)!!.exercises.first().name
        app.logSet(hoy, ej, 1, 40.0, 10, null)
        abrir(app)
        pestana("Entrenar"); tocar("Biblioteca de ejercicios")
        existe("Tus ejercicios")
        existe("última vez: ${dateLabel(hoy).lowercase()}")
        captura("biblioteca")
        rule.onAllNodesWithText(ej).onFirst().performClick()
        rule.waitForIdle()
        val historial = rule.onAllNodesWithText("Tu historial").onFirst().fetchSemanticsNode().boundsInRoot.top
        val tecnica = rule.onAllNodesWithText("Cómo se hace").onFirst().fetchSemanticsNode().boundsInRoot.top
        assertTrue(historial < tecnica, "«Tu historial» va antes que «Cómo se hace»")
        captura("ficha-con-historial")
        tocar("Cerrar")

        // Buscando algo que no está: crearlo con ese nombre
        rule.onNode(hasSetTextAction() and hasText("Buscar")).performTextInput("Zancada imposible")
        rule.waitForIdle()
        assertEquals(0, cuantos("Tus ejercicios"))
        existe("Ningún ejercicio con «Zancada imposible»")
        tocar("Nuevo ejercicio «Zancada imposible»")
        existe("Nuevo ejercicio")
        assertEquals(2, rule.onAllNodes(hasSetTextAction() and hasText("Zancada imposible")).fetchSemanticsNodes().size)  // el buscador y el nombre
    }

    // ------------------------------------------- la serie se lee a un metro (decisión 1 de Gabriel, d1-especificacion.md §8)

    /** Lo que mide un nodo, en dp. */
    private fun medida(nodo: SemanticsNodeInteraction): Pair<Float, Float> {
        val densidad = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val n = nodo.fetchSemanticsNode()
        return (n.size.width / densidad) to (n.size.height / densidad)
    }
    private fun texto(nodo: SemanticsNodeInteraction): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { nodo.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()
    /** El tamaño con el que se dibujó una cifra, en dp: los sp crecen con la letra del sistema y los dp, no. */
    private fun cifra(nodo: SemanticsNodeInteraction): Float =
        texto(nodo).layoutInput.style.fontSize.value * RuntimeEnvironment.getApplication().resources.configuration.fontScale

    /**
     * El peor caso de la decisión 1: móvil pequeño (320 dp) y letra de accesibilidad (2,0). Con «102,5» kg, las cifras se
     * leen a un metro (64 dp o más) y no se parten, − y + miden 56 dp y «Serie hecha» se ve entera sin desplazar.
     */
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun laSerieSeLeeAUnMetroA320dpConLaLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        val app = cuenta()
        abrir(app)
        empezar(app)
        // El peso se escribe en la tarjeta, sin diálogo: «102,5» es la cifra más ancha de la regla
        rule.onNode(hasSetTextAction() and hasContentDescription("kg")).performTextReplacement("102,5")
        rule.waitForIdle()
        captura("fuerza-un-metro-320-letra-2")

        for (nodo in listOf(rule.onNodeWithText("102,5"), rule.onNodeWithContentDescription("repeticiones"))) {
            assertTrue(cifra(nodo) >= 64f, "la cifra mide ${cifra(nodo)} dp y a un metro se lee desde 64")
            val r = texto(nodo)
            assertEquals(1, r.lineCount, "la cifra, en una línea")
            assertFalse(r.isLineEllipsized(0) || r.didOverflowHeight, "la cifra entera, sin cortarse")
        }
        for (boton in listOf("Menos peso", "Más peso", "Menos repeticiones", "Más repeticiones")) {
            val (ancho, alto) = medida(rule.onNodeWithContentDescription(boton))
            assertTrue(ancho >= 55.5f && alto >= 55.5f, "«$boton» mide ${ancho.toInt()}×${alto.toInt()} dp y tiene que medir 56")
        }
        // «Serie hecha», entera en la pantalla y sin desplazar: va en la barra de acción (R3b C2)
        val pantalla = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val hecha = rule.onNodeWithText("Serie hecha")
        val caja = hecha.fetchSemanticsNode().boundsInRoot
        assertTrue(caja.top >= pantalla.top && caja.bottom <= pantalla.bottom + 0.5f,
            "«Serie hecha» se sale de la pantalla: $caja de $pantalla")
        assertTrue(medida(hecha).second >= 55.5f, "«Serie hecha» mide ${medida(hecha).second} dp de alto")

        // Un toque en + es un paso, no dos (el gesto que repite no se suma al clic de accesibilidad)
        rule.onNodeWithContentDescription("Más peso").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("105").assertExists()

        // En el descanso, el reloj también se lee a un metro y −15 s, +15 s y «Saltar» están a la vista, de 56 dp
        tocar("Serie hecha")
        captura("fuerza-descanso-320-letra-2")
        assertTrue(cifra(rule.onNodeWithText(app.queda())) >= 64f)
        for (boton in listOf("−15 s", "+15 s", "Saltar")) {
            rule.onNodeWithText(boton).assertIsDisplayed()
            assertTrue(medida(rule.onNodeWithText(boton)).second >= 55.5f, "«$boton» no mide 56 dp de alto")
        }
    }

    @Test fun capturasConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        val app = cuenta()
        abrir(app)
        empezar(app)
        tocar("Serie hecha")
        captura("descanso-letra-2")
        atras()
        pestana("Entrenar"); tocar("Rutinas de fuerza"); tocar("Nueva rutina")
        captura("editor-letra-2")
        tocar("Añadir ejercicios")
        captura("editor-anadir-letra-2")
    }
}

/** Un GPX de carrera de un minuto a 3 m/s, hace dos días. */
private val GPX = """<?xml version="1.0" encoding="UTF-8"?>
<gpx creator="pruebas" version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Rodaje</name><type>running</type><trkseg>
""" + (0..60).joinToString("\n") { t ->
    "<trkpt lat=\"${38.5 + t * 3 / 111195.0}\" lon=\"-0.1\"><time>2026-11-14T07:%02d:%02dZ</time></trkpt>".format(30 + t / 60, t % 60)
} + "\n</trkseg></trk></gpx>"
