package app.brivel.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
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

// T7.4 (R5 §P1): la cabecera «título primero» de Android: el título de 26, en el mismo sitio en todas las pestañas, con el
// subtítulo debajo y la acción en 48 dp. Capturas en build/verificacion/t74/ (a 360 dp y a 320 dp con la letra al doble).
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class T74Test {
    @get:Rule val rule = createComposeRule()

    private fun arrancar(): BrivelApp {
        val app = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
            days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        app.setGoal(GoalKind.FITNESS)
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        return app
    }

    private fun titulo(texto: String) = rule.onNode(hasText(texto) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    private fun arriba(texto: String) = titulo(texto).fetchSemanticsNode().boundsInRoot.top

    private fun recorrer(carpeta: String) {
        arrancar()
        val salida = File("build/verificacion/t74/$carpeta").apply { deleteRecursively(); mkdirs() }
        val tops = mutableMapOf<String, Float>()
        for (p in listOf("Hoy", "Entrenar", "Progreso", "Perfil")) {
            if (p != "Hoy") rule.onNode(hasText(p) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
            rule.waitForIdle()
            tops[p] = arriba(p)
            rule.onRoot().captureRoboImage(File(salida, "${p.lowercase()}.png").path)
        }
        assertEquals(1, tops.values.toSet().size, "el título de cada pestaña, a la misma altura: $tops")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi") fun elTituloEstaEnElMismoSitioEnTodasLasPestanas() = recorrer("360dp")

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun conLaLetraAlDobleEnUnMovilPequeno() {
        RuntimeEnvironment.setFontScale(2f)
        recorrer("320dp-letra-2")
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi") fun laAccionDePerfilYElVolverMidenAlMenos48() {
        arrancar()
        rule.onNode(hasText("Perfil") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNodeWithContentDescription("Ajustes").assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        rule.onNodeWithContentDescription("Ajustes").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Volver a Perfil").assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        titulo("Ajustes")
    }

    private fun primeraPantalla(carpeta: String) {
        val app = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        for (t in listOf("El sistema operativo de tu cuerpo", "Gratis, sin cuenta y con tus datos en este móvil.", "Empezar",
            "Ya uso Brivel en otro dispositivo", "Política de privacidad")) {
            runCatching { rule.onNodeWithText(t).performScrollTo() }  // fijo abajo, o dentro del desplazamiento con la letra grande
            rule.onNodeWithText(t).assertIsDisplayed()
        }
        rule.onNodeWithText("Política de privacidad").assertHasClickAction()  // la política sigue enlazada (CUMPLIMIENTO, 1)
        rule.onNodeWithText("Ya uso Brivel en otro dispositivo").assertHeightIsAtLeast(48.dp)
        rule.onRoot().captureRoboImage(File(File("build/verificacion/t74-primera/$carpeta").apply { mkdirs() }, "primera-pantalla.png").path)
        rule.onNodeWithText("Ya uso Brivel en otro dispositivo").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Código del otro dispositivo").assertIsDisplayed()  // el camino de quien ya tiene datos sigue ahí
        rule.onNodeWithContentDescription("Atrás").performClick()
        rule.waitForIdle()
        runCatching { rule.onNodeWithText("Empezar").performScrollTo() }
        rule.onNodeWithText("Empezar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("¿Cómo quieres usar Brivel?").assertIsDisplayed()  // «Empezar» sigue siendo 1 toque hasta la primera pregunta
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi") fun laPrimeraPantallaEnseñaHoyYEnlazaLaPolitica() = primeraPantalla("360dp")

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun laPrimeraPantallaConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        primeraPantalla("320dp-letra-2")
    }
}
