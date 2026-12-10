package app.brivel.android

import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.SPORT_LABEL
import app.brivel.app.UserProfile
import app.brivel.app.MOVE_HERE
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
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// UX T2 (decisión 1 del director del 2026-12-05, R4 P-01/P-02, R3a P6), como web/e2e/deshacer.spec.ts: un solo aviso
// (Notice.kt) que dura 10 s con «Deshacer» y 4 s sin acción, no se va con el foco dentro ni, con TalkBack, solo; cada
// acción reversible se deshace desde él y tiene además su camino fijo sin límite de tiempo. Lunes 16 de noviembre de
// 2026: hoy tocan unas series de carrera (la primera) y fuerza. El teclado (requestFocus y Enter) hace de D-pad y de
// teclado físico. Las capturas del aviso, en claro, oscuro y letra al doble, quedan en build/verificacion/aviso/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class DeshacerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val hoy = "2026-11-16"

    private fun cuenta() =
        BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
            setGoal(GoalKind.FITNESS)
        }

    /** «Carrera»: el deporte de la primera sesión de hoy, como lo nombra el aviso. */
    private fun BrivelApp.primera() = SPORT_LABEL.getValue(todayScreen().day.items.first().sport)

    private var oscuro by mutableStateOf(false)
    private lateinit var modo: InputModeManager

    private fun abrir(app: BrivelApp) {
        rule.setContent { modo = LocalInputModeManager.current; BrivelTheme(dark = oscuro) { Root(app) } }
        rule.waitForIdle()
    }

    private fun captura(nombre: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(File("build/verificacion/aviso").apply { mkdirs() }, "$nombre.png").path)
    }

    private fun tocar(texto: String) {
        val nodo = rule.onAllNodesWithText(texto).onFirst()
        runCatching { nodo.performScrollTo() }  // fuera de una lista con desplazamiento ya está a la vista
        nodo.performClick()
        rule.waitForIdle()
    }

    /** El foco del teclado o el D-pad en el control (al tacto, Compose no lo da a un botón). */
    private fun enfocar(nodo: SemanticsNodeInteraction) {
        rule.runOnIdle { modo.requestInputMode(InputMode.Keyboard) }
        nodo.requestFocus()
    }

    /** Con el teclado o el D-pad: el foco en el control y Enter. */
    private fun conTeclado(nodo: SemanticsNodeInteraction) {
        enfocar(nodo)
        nodo.performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
    }

    private fun cuantos(texto: String) = rule.onAllNodesWithText(texto).fetchSemanticsNodes().size
    private fun aviso(texto: String) = rule.onNodeWithText(texto).assertIsDisplayed()
    private fun aviso(texto: Regex) = rule.onNode(SemanticsMatcher("texto ~ $texto") { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { texto.matches(it.text) }
    }).assertIsDisplayed()
    private val deshacer get() = rule.onNodeWithText("Deshacer")
    private fun pasan(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun atras() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun laHeHechaSeDeshaceYNoLaHiceEsElCaminoFijo() {
        val app = cuenta()
        abrir(app)
        val sport = app.todayScreen().day.items.first().sport
        val nombre = app.primera()
        conTeclado(rule.onAllNodesWithText("La he hecho").onFirst())
        aviso("$nombre: hecha")
        deshacer.assertIsDisplayed()
        assertTrue(app.isMarkedDone(hoy, sport))
        // El botón pulsado ya no está: el foco pasa al siguiente de la tarjeta, no a ninguna parte (R4 P-08)
        rule.onAllNodesWithText("Detalles ›").onFirst().assertIsFocused()

        conTeclado(deshacer)
        aviso("Deshecho")
        assertEquals(0, cuantos("Deshacer"))
        assertFalse(app.isMarkedDone(hoy, sport))
        rule.onAllNodesWithText("Detalles ›").onFirst().assertIsFocused()  // el mismo siguiente, que sigue ahí

        // El camino fijo, sin límite de tiempo: «No la hice» en el detalle. Con las preguntas en «Tu cuerpo hoy» (T3), la
        // primera sesión queda a la altura del aviso y el toque caería en él: se espera a que se vaya (4 s y 10 s)
        pasan(5_000)
        tocar("La he hecho")
        pasan(11_000)
        tocar("Detalles ›")
        tocar("No la hice")
        aviso("$nombre: pendiente")
        deshacer.assertIsDisplayed()
        assertFalse(app.isMarkedDone(hoy, sport))
        assertEquals(0, cuantos("No la hice"))
        rule.onAllNodesWithText("La he hecho").onFirst().assertIsDisplayed()

        // El atrás vuelve a Hoy y ni deshace ni cierra el aviso
        atras()
        rule.onAllNodesWithText("Detalles ›").onFirst().assertIsDisplayed()
        aviso("$nombre: pendiente")
        assertFalse(app.isMarkedDone(hoy, sport))
    }

    @Test fun enElDetalleElFocoVaDeLaHeHechaANoLaHice() {
        abrir(cuenta())
        tocar("Detalles ›")
        conTeclado(rule.onAllNodesWithText("La he hecho").onFirst())
        rule.onNodeWithText("No la hice").assertIsFocused()  // en el mismo sitio: lo siguiente es su contrario
        conTeclado(deshacer)
        rule.onAllNodesWithText("La he hecho").onFirst().assertIsFocused()
    }

    @Test fun hoyNoPuedoYPrefieroEntrenarSeDeshacen() {
        val app = cuenta()
        abrir(app)
        tocar("Detalles ›")
        tocar("Hoy no puedo entrenar")
        aviso(Regex("^Hoy no entrenas(\\. La \\p{L}+ (pasa al \\p{L}+|no cabe en lo que queda de semana))+$"))  // una frase por sesión
        assertTrue(app.todayScreen().day.items.isEmpty())
        tocar("Deshacer")
        aviso("Deshecho")
        assertTrue(app.todayScreen().day.items.isNotEmpty())
        rule.onNodeWithText("Hoy no puedo entrenar").assertIsDisplayed()

        tocar("Hoy no puedo entrenar")
        tocar("Prefiero entrenar hoy")
        aviso(Regex("^Hoy entrenas: .+$"))
        assertTrue(app.todayScreen().day.items.isNotEmpty())
        tocar("Deshacer")
        aviso("Deshecho")
        assertTrue(app.todayScreen().day.items.isEmpty())
        rule.onNodeWithText("Prefiero entrenar hoy").assertIsDisplayed()
    }

    @Test fun moverLaSesionSeDeshaceYVuelveAHoy() {
        val app = cuenta()
        abrir(app)
        val slot = app.todayScreen().day.items.first().slot
        val nombre = app.primera()
        val destino = app.moveSheet(hoy, slot).days.first { it.action == MOVE_HERE }
        tocar("Detalles ›")
        tocar("Moverla a otro día")  // la hoja «Mover» (R3a P4)
        rule.onNodeWithContentDescription("$MOVE_HERE: ${destino.day}").performScrollTo().performClick()
        rule.waitForIdle()
        aviso(Regex("^$nombre: movida al \\p{L}+$"))
        assertTrue(app.todayScreen().day.items.none { it.slot == slot })
        tocar("Deshacer")
        aviso("Deshecho")
        assertTrue(app.data.moves.isEmpty())
        rule.onNodeWithText("Moverla a otro día").assertIsDisplayed()
    }

    @Test fun quitarUnWidgetSeDeshaceEnSuSitioYConSuTamano() {
        val app = cuenta().apply { addWidget("hrv", false); addWidget("sleep", false) }
        val antes = app.todayWidgets().map { it.key to it.wide }
        abrir(app)
        rule.onNodeWithContentDescription("Opciones de Variabilidad del pulso").performScrollTo()
        conTeclado(rule.onNodeWithContentDescription("Opciones de Variabilidad del pulso"))
        tocar("Quitar de Hoy")  // el menú es otra ventana, con su propio modo de entrada: Hoy sigue con el teclado
        aviso("Variabilidad del pulso: quitado de Hoy")
        assertEquals(1, cuantos("Variabilidad del pulso: quitado de Hoy"))  // el texto del núcleo, sin repetirlo la pantalla
        rule.onNodeWithContentDescription("Opciones de Sueño").assertIsFocused()  // el widget siguiente
        tocar("Deshacer")
        assertEquals(antes, app.todayWidgets().map { it.key to it.wide })  // en su sitio, no al final, y medio
    }

    @Test fun quitarUnEjercicioSinSeriesSeDeshaceYConSeriesSePregunta() {
        val app = cuenta().apply {
            startWorkout(null)
            addWorkoutExercise("Sentadilla con barra")
            addWorkoutExercise("Remo con mancuerna")
            logSet(hoy, "Sentadilla con barra", 1, 60.0, 8, null)
        }
        abrir(app)
        rule.onNode(hasText("Entrenar") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        tocar("Seguir con la fuerza")
        tocar("Sesión")
        rule.onNodeWithContentDescription("Quitar Remo con mancuerna").performScrollTo().performClick()
        rule.waitForIdle()
        aviso("Remo con mancuerna: quitado del entreno")  // lo reversible se deshace: no se pregunta
        captura("fuerza-quitar-ejercicio")  // encima de la sesión a pantalla completa
        assertEquals(0, rule.onAllNodes(isDialog()).fetchSemanticsNodes().size)
        tocar("Deshacer")
        aviso("Deshecho")
        rule.onNodeWithContentDescription("Quitar Remo con mancuerna").assertExists()

        // Con series apuntadas se pregunta antes, y no hay «Deshacer»
        rule.onNodeWithContentDescription("Quitar Sentadilla con barra").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Quitar") and hasAnyAncestor(isDialog())).performClick()
        rule.waitForIdle()
        aviso("Ejercicio quitado")
        assertEquals(0, cuantos("Deshacer"))
    }

    @Test fun capturasDelAviso() {
        abrir(cuenta())
        tocar("La he hecho")
        captura("hoy-claro")
        oscuro = true
        captura("hoy-oscuro")
        tocar("Detalles ›")
        captura("detalle-no-la-hice-oscuro")
    }

    @Test fun capturaConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        abrir(cuenta())
        tocar("Detalles ›")
        tocar("Hoy no puedo entrenar")  // el aviso más largo
        captura("hoy-no-puedo-letra-2")
    }

    @Test fun duraDiezSegundosConAccionYCuatroSinEllaYNoSeVaConElFocoDentro() {
        val app = cuenta()
        val nombre = app.primera()
        abrir(app)
        tocar("La he hecho")
        aviso("$nombre: hecha")
        pasan(9_000)
        deshacer.assertIsDisplayed()
        pasan(2_000)
        assertEquals(0, cuantos("$nombre: hecha"))

        // Con el foco dentro no se va; al salir, vuelve a contar los 10 s enteros
        tocar("Detalles ›")
        tocar("No la hice")
        enfocar(deshacer)
        pasan(60_000)
        deshacer.assertIsDisplayed()
        enfocar(rule.onAllNodesWithText("La he hecho").onFirst())  // sale el foco
        pasan(9_000)
        deshacer.assertIsDisplayed()
        pasan(2_000)
        assertEquals(0, cuantos("$nombre: pendiente"))

        // Sin acción, 4 s
        tocar("La he hecho")
        tocar("Deshacer")
        aviso("Deshecho")
        pasan(3_000)
        aviso("Deshecho")
        pasan(2_000)
        assertEquals(0, cuantos("Deshecho"))
    }

    @Test fun conTalkBackElAvisoConDeshacerNoSeVaSolo() {
        val lector = RuntimeEnvironment.getApplication().getSystemService(AccessibilityManager::class.java)
        shadowOf(lector).setEnabled(true)
        shadowOf(lector).setTouchExplorationEnabled(true)
        val app = cuenta()
        val nombre = app.primera()
        abrir(app)
        tocar("La he hecho")
        pasan(120_000)
        aviso("$nombre: hecha")
        deshacer.assertIsDisplayed()
        // Lo cierra la acción siguiente: el aviso nuevo sustituye al anterior al momento, sin cola
        tocar("Deshacer")
        aviso("Deshecho")
        assertEquals(0, cuantos("$nombre: hecha"))
        pasan(5_000)  // sin acción, se va solo también con el lector: lo ha leído al salir
        assertEquals(0, cuantos("Deshecho"))
    }
}
