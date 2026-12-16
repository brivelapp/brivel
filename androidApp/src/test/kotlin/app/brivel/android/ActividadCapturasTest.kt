package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.UserProfile
import app.brivel.app.readActivity
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

// Capturas del detalle de una actividad a 320 dp con letra 1,0 y 2,0 (AC-2): la pantalla alta, para ver todo sin desplazarse.
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w320dp-h6000dp-xhdpi")
class ActividadCapturasTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun captura(nombre: String, escala: Float) {
        RuntimeEnvironment.setFontScale(escala)
        val app = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60)))
            setGoal(GoalKind.FITNESS)
        }
        val id = app.addRead(readActivity(tcxConVueltas()))
        val scope = kotlinx.coroutines.MainScope()
        rule.setContent { BrivelTheme { ActivitySheet(app, Act(app, scope, Notices(scope), {}), id) {} } }
        rule.waitForIdle()
        val carpeta = File("build/verificacion/actividad").apply { mkdirs() }
        if (rule.onAllNodes(isRoot()).fetchSemanticsNodes().size > 1) captureScreenRoboImage(File(carpeta, "$nombre.png").path)
    }

    @Test fun detalleLetra1() = captura("detalle-320-letra-1", 1f)
    @Test fun detalleLetra2() = captura("detalle-320-letra-2", 2f)
}
