package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.hasContentDescription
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.EDIT_TODAY_CLOSED
import app.brivel.app.GoalKind
import app.brivel.app.UserProfile
import com.github.takahirom.roborazzi.captureRoboImage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse

// «Editar Hoy» en Android (d2, decisión 2 de Gabriel, 2026-12-09): el atrás del sistema cierra el modo y no la app, Subir y
// Bajar de 48 dp siempre a la vista, y el orden y el modo sobreviven a girar la pantalla. Capturas en build/verificacion/d2/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class EditarHoyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun cuenta() =
        BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
            setGoal(GoalKind.FITNESS)
            addWidget("sleep", false); addWidget("hrv", false); addWidget("steps", true)
        }

    private fun abrir(app: BrivelApp) = StateRestorationTester(rule).apply {
        setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
    }

    private fun tocar(texto: String) {
        val nodo = rule.onAllNodesWithText(texto).onFirst()
        runCatching { nodo.performScrollTo() }
        nodo.performClick()
        rule.waitForIdle()
    }

    private fun atras() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun claves(app: BrivelApp) = app.widgetSlots.map { it.key }
    private fun dicho() = rule.onNode(SemanticsMatcher("región viva") { it.config.getOrNull(SemanticsProperties.LiveRegion) != null },
        useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    @Test fun elAtrasDelSistemaCierraElModoYNoLaApp() {
        abrir(cuenta())
        tocar("Editar")
        rule.onNodeWithText("Listo").assertExists()
        atras()
        rule.onNodeWithText("Editar").assertExists()
        assertEquals(0, rule.onAllNodesWithText("Listo").fetchSemanticsNodes().size)
        assertFalse(rule.activity.isFinishing, "el atrás dentro del modo no sale de la app")
        assertEquals(EDIT_TODAY_CLOSED, dicho())
    }

    @Test fun subirYBajarMidenYEstanDeshabilitadosEnLosExtremos() {
        abrir(cuenta())
        tocar("Editar")
        for (d in listOf("Subir Sueño", "Bajar Sueño", "Subir Pasos de ayer", "Bajar Esta semana"))
            rule.onNodeWithContentDescription(d).performScrollTo().assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithContentDescription("Subir Esta semana").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Bajar Pasos de ayer").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Subir Sueño").assertIsEnabled()
        // Los tamaños, dibujados: ni «Medio» ni «Ancho» escritos a la vista
        assertEquals(0, rule.onAllNodesWithText("Medio").fetchSemanticsNodes().size)
        assertEquals(4, rule.onAllNodesWithContentDescription("Medio").fetchSemanticsNodes().size)  // el lector sí lo dice
    }

    @Test fun elOrdenYElModoSobrevivenAGirar() {
        val app = cuenta()
        val giro = abrir(app)
        tocar("Editar")
        rule.onNodeWithContentDescription("Bajar Esta semana").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("sleep", "week", "hrv", "steps"), claves(app))
        assertEquals("Esta semana, ahora 2.º de 4", dicho())
        giro.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText("Listo").assertExists()  // sigue en el modo
        assertEquals(listOf("sleep", "week", "hrv", "steps"), claves(app))
        rule.onNodeWithContentDescription("Subir Sueño").performScrollTo(); rule.onNodeWithContentDescription("Subir Esta semana").performScrollTo()
        val arriba = { d: String -> rule.onNodeWithContentDescription(d).fetchSemanticsNode().boundsInRoot.top }
        assert(arriba("Subir Sueño") < arriba("Subir Esta semana")) { "el orden nuevo se pinta tras girar: ${arriba("Subir Sueño")} ${arriba("Subir Esta semana")}" }
    }

    @Test fun mantenerPulsadoYArrastrarCambiaElOrdenYLoAnuncia() {
        val app = cuenta()
        abrir(app)
        tocar("Editar")
        val sueno = rule.onAllNodesWithText("Sueño").onFirst().performScrollTo()
        sueno.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(800)  // el tiempo de «mantener pulsado»
        sueno.performTouchInput { repeat(10) { moveBy(Offset(0f, -150f)) } }
        sueno.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(listOf("sleep", "week", "hrv", "steps"), claves(app))
        assertEquals("Sueño, ahora 1.º de 4", dicho())
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun capturaConLaLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        abrir(cuenta())
        tocar("Editar")
        rule.onRoot().captureRoboImage(File(File("build/verificacion/d2/320dp-letra-2").apply { mkdirs() }, "editar-hoy.png").path)
        rule.onNodeWithContentDescription("Bajar Sueño").performScrollTo()
        rule.onRoot().captureRoboImage(File("build/verificacion/d2/320dp-letra-2/editar-hoy-abajo.png").path)
    }

    @Test fun capturaA360() {
        abrir(cuenta())
        tocar("Editar")
        rule.onRoot().captureRoboImage(File(File("build/verificacion/d2/360dp").apply { mkdirs() }, "editar-hoy.png").path)
    }
}
