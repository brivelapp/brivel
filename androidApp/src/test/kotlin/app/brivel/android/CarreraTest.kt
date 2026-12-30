package app.brivel.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.brivel.app.BrivelApp
import com.github.takahirom.roborazzi.captureRoboImage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals

/** «Preparar una carrera» pregunta dentro de su tarjeta (Gabriel, 2026-12-31: «no se siente bien integrado»). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class CarreraTest {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "w360dp-h1100dp-xxhdpi") fun claro() = alta("claro")
    @Test @Config(qualifiers = "w360dp-h1100dp-night-xxhdpi") fun oscuro() = alta("oscuro")

    private fun arriba(texto: String) = rule.onNodeWithText(texto).fetchSemanticsNode().boundsInRoot.top

    private fun alta(modo: String) {
        val app = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
        rule.setContent { BrivelTheme { Root(app) } }
        rule.onNodeWithText("Empezar").performClick()
        rule.onNodeWithText("Preparar una carrera").performClick()
        rule.waitForIdle()
        assert(arriba("Nombre de la carrera") < arriba("Cardio y salud")) { "el formulario va dentro de su tarjeta, antes de la siguiente" }
        rule.onNodeWithText("Nombre de la carrera").performTextInput("Maratón de Valencia")
        // Con coma: se borraba al teclearla y quedaba «422»
        for (c in "42,2") rule.onNodeWithText("Distancia en km (opcional)").performScrollTo().performTextInput(c.toString())
        assertEquals("42,2", rule.onNodeWithText("Distancia en km (opcional)").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        rule.onNodeWithText("Siguiente").assertIsNotEnabled()  // falta la fecha
        rule.onRoot().captureRoboImage(File(File("build/verificacion/carrera").apply { mkdirs() }, "carrera-$modo.png").path)
        rule.onNodeWithText("Elegir fecha").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cancelar").performClick()
        rule.onNodeWithText("Cardio y salud").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nombre de la carrera").assertDoesNotExist()
        rule.onNodeWithText("Siguiente").assertIsEnabled()
    }
}
