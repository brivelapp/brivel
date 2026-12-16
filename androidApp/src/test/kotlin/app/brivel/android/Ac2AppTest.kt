package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.NBSP
import app.brivel.app.UserProfile
import app.brivel.app.readActivity
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.MainScope
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// AC-2 en Android (auditoría de la actividad, 2026-12-16), como web/e2e/actividades.spec.ts: orden de la pantalla, borrar con
// «Deshacer», vueltas en tarjetas con letra grande y el resumen del recorrido como descripción.
/** Una salida en bici de 15 min con 3 vueltas, un circuito, pulso que sube y potencia constante: tiene de todo lo que pinta el detalle. */
internal fun tcxConVueltas(): ByteArray {
    val laps = (0 until 3).joinToString("") { l ->
        val points = (0 until 60).joinToString("") { i ->
            val t = l * 300 + i * 5
            val ang = t / 900.0 * 2 * Math.PI
            "<Trackpoint><Time>2026-11-16T07:${"%02d".format(t / 60)}:${"%02d".format(t % 60)}Z</Time><Position><LatitudeDegrees>${38.6 + 0.01 * Math.sin(ang)}</LatitudeDegrees>" +
                "<LongitudeDegrees>${-0.1 + 0.01 * Math.cos(ang)}</LongitudeDegrees></Position><AltitudeMeters>${100 + 10 * Math.sin(ang * 2)}</AltitudeMeters>" +
                "<DistanceMeters>${t * 8.0}</DistanceMeters><HeartRateBpm><Value>${120 + t / 10 + i % 7}</Value></HeartRateBpm>" +
                "<Extensions><TPX xmlns=\"http://www.garmin.com/xmlschemas/ActivityExtension/v2\"><Watts>210</Watts></TPX></Extensions></Trackpoint>"
        }
        "<Lap StartTime=\"2026-11-16T07:00:00Z\"><TotalTimeSeconds>300</TotalTimeSeconds><DistanceMeters>2400</DistanceMeters>" +
            "<AverageHeartRateBpm><Value>${130 + l * 15}</Value></AverageHeartRateBpm><Track>$points</Track></Lap>"
    }
    return ("<?xml version=\"1.0\"?><TrainingCenterDatabase><Activities><Activity Sport=\"Biking\"><Id>2026-11-16T07:00:00Z</Id>$laps</Activity></Activities></TrainingCenterDatabase>").encodeToByteArray()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w320dp-h640dp-xhdpi")
class Ac2AppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun cuenta() = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60)))
        setGoal(GoalKind.FITNESS)
    }

    private val scope = MainScope()
    private val notices = Notices(scope)

    private fun abrir(app: BrivelApp, escala: Float = 1f): String {
        RuntimeEnvironment.setFontScale(escala)
        val id = app.addRead(readActivity(tcxConVueltas()))
        rule.setContent { BrivelTheme { ActivitySheet(app, Act(app, scope, notices, {}), id) {} } }
        rule.waitForIdle()
        return id
    }

    private fun y(nodo: androidx.compose.ui.test.SemanticsNodeInteraction) = nodo.fetchSemanticsNode().positionInRoot.y

    @Test fun elOrdenEsCifrasVueltasZonasGraficasRecorridoMejoresMarcasBorrar() {
        val app = cuenta(); val id = abrir(app)
        val a = app.activity(id)!!
        assertTrue(a.bests.isNotEmpty() && a.charts.isNotEmpty() && a.trackSummary.isNotEmpty() && a.laps.isNotEmpty())
        val orden = listOf(
            rule.onNode(hasText(a.source, substring = true)),
            rule.onNode(hasContentDescription(a.laps.first().label)),
            rule.onNode(hasText(a.zonesTitle)),
            rule.onNode(hasContentDescription(a.charts.first { it.constant == null }.summary)),
            rule.onNode(hasContentDescription(a.trackSummary)),
            rule.onNode(hasText(a.bestsTitle)),
            rule.onNode(hasText("Borrar la actividad")),
        ).map { y(it) }
        assertEquals(orden.sorted(), orden, "cifras → vueltas → zonas → gráficas → recorrido → mejores marcas → borrar: $orden")
        assertEquals(orden.distinct(), orden)
    }

    @Test fun elResumenDelRecorridoEsSuDescripcion() {
        val app = cuenta(); val id = abrir(app)
        rule.onNode(hasContentDescription(app.activity(id)!!.trackSummary)).assertExists()
    }

    @Test fun borrarNoPreguntaYElAvisoDeshace() {
        val app = cuenta(); val id = abrir(app)
        rule.onNode(hasText("Borrar la actividad")).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasText("¿Borrar esta actividad?")).assertDoesNotExist()  // sin diálogo de confirmación
        assertTrue(app.activities().none { it.id == id })
        val aviso = notices.state.currentSnackbarData!!
        assertTrue(aviso.visuals.message.startsWith("Actividad borrada: ya no cuenta en tu plan ni en Progreso"))
        assertEquals("Deshacer", aviso.visuals.actionLabel)
        aviso.performAction()
        rule.waitForIdle()
        assertTrue(app.activities().any { it.id == id }, "al deshacer vuelve la actividad")
    }

    @Test fun conLetraGrandaLasVueltasSonTarjetasYNingunaUnidadSeParte() {
        val app = cuenta(); val id = abrir(app, 2f)
        val a = app.activity(id)!!
        val unidades = Regex("\\d$NBSP(km/h|km|/km|ppm|W|m|min|s|h)\\b")
        var vistas = 0
        rule.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(hasContentDescription(a.laps.first().label)) or hasText(NBSP, substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().forEach { n ->
                val texto = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text } ?: return@forEach
                if (!unidades.containsMatchIn(texto)) return@forEach
                val r = mutableListOf<TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }
                r.firstOrNull()?.let { assertEquals(1, it.lineCount, "«$texto» se parte en ${it.lineCount} líneas"); vistas++ }
            }
        assertTrue(vistas >= 6, "se comprobaron $vistas cifras con unidad")
    }
}
