package app.brivel.android

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.brivel.app.BrivelApp
import app.brivel.app.DailyHealth
import app.brivel.app.GoalKind
import app.brivel.app.HealthSnapshot
import app.brivel.app.UserProfile
import app.brivel.app.Workout
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capturas de lo que solo se ve al abrirlo (build/verificacion/abiertos): los desplegables de Perfil y Progreso y una medalla. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1900dp-xhdpi")
class DesplegablesTest {
    @get:Rule val rule = createComposeRule()

    private fun app() = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }).apply {
        val hoy = LocalDate(2026, 11, 16)
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        setGoal(GoalKind.FITNESS)
        importHealth(HealthSnapshot("Health Connect", (1..90).map { DailyHealth(hoy.minus(DatePeriod(days = it)).toString(), 420.0 + it % 40, 55.0 + it % 7, 52.0, 72.0, 9000.0, 48.0) },
            (1..40).map { Workout("w$it", "running", "${hoy.minus(DatePeriod(days = 2 * it))}T07:00:00", 45.0, 145.0, 172.0, listOf(300.0, 1200.0, 900.0, 300.0, 200.0, 100.0, 0.0), 9000.0) }, hoy.toString()))
    }

    private fun foto(nombre: String, pestana: String, vararg abrir: String) {
        rule.setContent { BrivelTheme { Root(app()) } }
        rule.onNodeWithText(pestana).performClick()
        for (t in abrir) { rule.waitForIdle(); rule.onAllNodesWithText(t).run { get(fetchSemanticsNodes().size - 1) }.performScrollTo().performClick() }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(File("build/verificacion/abiertos").apply { mkdirs() }, "$nombre.png").path)
    }

    @Test fun perfil() = foto("perfil", "Perfil", "Deportes", "Fuerza", "Año de nacimiento")
    @Test fun progreso() = foto("progreso", "Progreso", "Tu cuerpo", "Predicciones de carrera", "Actividades recientes")
    @Test fun medalla() = foto("medalla", "Progreso", "Medallas", "Dorsal puesto")
}
