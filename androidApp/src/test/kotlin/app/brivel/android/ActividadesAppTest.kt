package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.brivel.app.BrivelApp
import app.brivel.app.DEVICE_ACTIVITY_NOTE
import app.brivel.app.GoalKind
import app.brivel.app.HealthSnapshot
import app.brivel.app.SPORT_LABEL
import app.brivel.app.UserProfile
import app.brivel.app.Workout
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
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// AC-1 (auditoría de la actividad, 2026-12-16), como web/e2e/actividades.spec.ts: toda actividad hecha que se ve se abre
// (Calendario, Hoy, Progreso), lo hecho fuera del plan lleva la misma tarjeta que lo planificado y una actividad del reloj
// abre su pantalla con su aviso y sin «Borrar». Lunes 16 de noviembre de 2026: carrera del reloj (cuenta por la sesión del
// plan) y bici del reloj (fuera del plan).
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi")
class ActividadesAppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val hoy = "2026-11-16"

    private fun cuenta() = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
            days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        setGoal(GoalKind.FITNESS)
        importHealth(HealthSnapshot("Health Connect", emptyList(), listOf(
            Workout("hc-run", "running", "${hoy}T07:30:00", 55.0, avgHr = 150.0, maxHr = 171.0, distanceMeters = 9000.0),
            Workout("hc-bike", "cycling", "${hoy}T18:00:00", 40.0, avgHr = 128.0, maxHr = 150.0, distanceMeters = 16000.0),
        ), hoy))
    }

    private fun abrir(app: BrivelApp) { rule.setContent { BrivelTheme { Root(app) } }; rule.waitForIdle() }
    private fun pestana(nombre: String) = rule.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    // «Esta semana» abre el Calendario con el hoy de la cuenta elegido (el del sistema puede ser otro mes)
    private fun irAlCalendarioDeHoy() { rule.onAllNodesWithText("Esta semana")[0].performScrollTo().performClick(); rule.waitForIdle() }
    private fun existe(texto: String) = rule.onAllNodesWithText(texto, substring = true)[0].assertExists()
    private fun ausente(texto: String) = assertEquals(0, rule.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().size, "no debería haber «$texto»")

    private fun fuera(app: BrivelApp) = assertNotNull(app.todayScreen().outside.singleOrNull(), "una sola, la bici").also { assertEquals("cycling", it.sport) }

    private fun abreElDetalleDelReloj(titulo: String) {
        val boton = rule.onNodeWithContentDescription("Ver la actividad: $titulo")
        boton.performScrollTo().assertHeightIsAtLeast(48.dp).performClick()  // 48 dp y con su etiqueta
        rule.waitForIdle()
        existe(DEVICE_ACTIVITY_NOTE)  // el aviso honesto de lo que Brivel no recibe
        existe("Pulso máximo")
        ausente("Borrar la actividad")  // una del reloj no se borra aquí
    }

    @Test fun laFilaDeHoyAbreElDetalleDeLoHechoFueraDelPlan() {
        val app = cuenta()
        val bici = fuera(app)
        abrir(app)
        existe(bici.title)
        existe(bici.subtitle!!)  // «Fuera del plan · a las 18:00 · …»
        abreElDetalleDelReloj(bici.title)
    }

    @Test fun laFilaDelCalendarioAbreElDetalleDeLoHechoFueraDelPlanYDeLoPlanificado() {
        val app = cuenta()
        val bici = fuera(app)
        val planificada = app.day(hoy).items.single { it.doneId != null }
        abrir(app)
        irAlCalendarioDeHoy()
        existe(bici.title)
        existe(planificada.title)
        // Las dos se abren, la del plan desde su sesión y la de fuera desde su tarjeta
        abreElDetalleDelReloj(bici.title)
        rule.onAllNodesWithText("Cerrar")[0].performClick(); rule.waitForIdle()
        abreElDetalleDelReloj(planificada.title)
    }

    @Test fun laTarjetaDeFueraDelPlanTieneLasMismasPartesQueLaPlanificada() {
        val app = cuenta()
        val bici = fuera(app)
        val plan = app.day(hoy).items.single { it.doneId != null }
        abrir(app)
        irAlCalendarioDeHoy()
        // Cada parte de una tarjeta de sesión hecha: deporte, «Hecha», minutos, título, cifras, subtítulo y botón de abrir
        for ((sport, titulo, minutos, cifras, subtitulo) in listOf(
            listOf(bici.sport, bici.title, "${bici.minutes}", bici.detail, bici.subtitle),
            listOf(plan.sport, plan.title, "${plan.doneMin}", plan.doneDetail, plan.doneNote),
        )) {
            assertNotNull(SPORT_LABEL[sport]); existe(SPORT_LABEL[sport]!!)
            existe(titulo!!); existe(minutos!!); existe(cifras!!); existe(subtitulo!!)
            rule.onNodeWithContentDescription("Ver la actividad: $titulo").assertExists()
        }
        assertTrue(bici.subtitle!!.startsWith("Fuera del plan · "))
        assertTrue(plan.doneNote!!.startsWith("a las ") && bici.subtitle!!.contains(" · a las "))  // misma frase, con «Fuera del plan» delante
        assertTrue(rule.onAllNodesWithText("Hecha").fetchSemanticsNodes().size >= 2)
    }

    @Test fun laFilaDeProgresoAbreElDetalleDeUnaActividadDelReloj() {
        val app = cuenta()
        val fila = app.progress().recent.first { it.own != null }
        abrir(app)
        pestana("Progreso").performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Actividades recientes")[0].performScrollTo().performClick(); rule.waitForIdle()  // el pliegue
        rule.onAllNodesWithText(fila.title).onLast().performScrollTo().performClick(); rule.waitForIdle()  // la fila se despliega
        abreElDetalleDelReloj(fila.title)
    }

    // ---------------------------------------------------------------- capturas del detalle a 320 dp, con letra 1,0 y 2,0

    private fun capturaDelDetalle(nombre: String, escala: Float) {
        RuntimeEnvironment.setFontScale(escala)
        val app = cuenta()
        val id = app.addRead(readActivity(File("../web/e2e/fixtures/salida.fit").readBytes()))
        val scope = kotlinx.coroutines.MainScope()
        rule.setContent { BrivelTheme { ActivitySheet(app, Act(app, scope, Notices(scope), {}), id) {} } }
        rule.waitForIdle()
        val carpeta = File("build/verificacion/actividad").apply { mkdirs() }
        if (rule.onAllNodes(isRoot()).fetchSemanticsNodes().size > 1) captureScreenRoboImage(File(carpeta, "$nombre.png").path)
    }

    @Test fun detalleLetra1() = capturaDelDetalle("detalle-320-letra-1", 1f)
    @Test fun detalleLetra2() = capturaDelDetalle("detalle-320-letra-2", 2f)
}
