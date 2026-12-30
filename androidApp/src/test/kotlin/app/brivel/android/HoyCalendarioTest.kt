package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import app.brivel.app.BrivelApp
import app.brivel.app.CONNECT_ACTION
import app.brivel.app.CONNECT_LINE
import app.brivel.app.CONNECT_TITLE
import app.brivel.app.DailyHealth
import app.brivel.app.GoalKind
import app.brivel.app.HealthSnapshot
import app.brivel.app.MOVE_SWAP
import app.brivel.app.READINESS_ASK
import app.brivel.app.Readiness
import app.brivel.app.SPORT_LABEL
import app.brivel.app.UserProfile
import app.brivel.app.dateLabel
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onRoot
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// UX T3, «Hoy y Calendario» (auditoría del 2026-12-03, R3a; t3-especificacion.md), como web/e2e/hoy-calendario.spec.ts:
// las tres preguntas dentro de «Tu cuerpo hoy» (P1), el título de cada widget abre su sitio y el atrás vuelve en un paso
// (P2, R4 P-11), mover en una hoja con «Intercambiar» (P4), «Enviar al reloj» en la tarjeta de Hoy y una sola invitación
// a conectar (P7, decisión 7) y el plan entero en su pantalla (decisión 10). Solo con la interfaz, como la usa una
// persona: fallan todas sobre T2. Lunes 16 de noviembre de 2026: hoy tocan unas series de carrera y fuerza.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class HoyCalendarioTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val hoy = "2026-11-16"
    private val sinRed = MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }

    private fun cuenta(datos: Memoria = Memoria(), secretos: Memoria = Memoria(), engine: HttpClientEngine = sinRed) =
        BrivelApp(datos, secretos, { LocalDate(2026, 11, 16) }, engine).apply {
            if (needsOnboarding) {
                saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                    days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
                setGoal(GoalKind.FITNESS)
            }
        }

    private fun abrir(app: BrivelApp) = StateRestorationTester(rule).apply {
        setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
    }

    private fun pestana(nombre: String) = rule.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    private fun tocar(texto: String, i: Int = 0) {
        val nodo = rule.onAllNodesWithText(texto)[i]
        runCatching { nodo.performScrollTo() }  // fuera de una lista con desplazamiento ya está a la vista
        nodo.performClick()
        rule.waitForIdle()
    }
    private fun existe(texto: String, parte: Boolean = false) = rule.onAllNodesWithText(texto, substring = parte).onFirst().assertExists()
    private fun cuantos(texto: String) = rule.onAllNodesWithText(texto).fetchSemanticsNodes().size
    private fun atras() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun alto(texto: String) = rule.onAllNodesWithText(texto).onFirst().fetchSemanticsNode().boundsInRoot

    // ---------------------------------------------------------------- P1 · «Tu cuerpo hoy» con las preguntas dentro

    @Test fun lasPreguntasVanEnTuCuerpoHoyYCambiarMisRespuestasParteDeLoRespondido() {
        val app = cuenta()
        val tester = abrir(app)
        assertEquals(0, cuantos("¿Cómo estás hoy?"))  // el widget ya no existe
        assertEquals(0, cuantos(READINESS_ASK))  // el porqué, a un toque (Gabriel, 2026-12-29: «mucha información»)
        tocar("Por qué")
        existe(READINESS_ASK)
        tocar("Ocultar")
        // En la tarjeta, encima de la sesión de hoy (antes, un widget debajo de ella)
        assertTrue(alto("¿Cómo has dormido? 3 preguntas").bottom < alto("Detalles").top)
        tocar("¿Cómo has dormido? 3 preguntas")
        tocar("2", 0)  // sueño
        tocar("4", 1)  // energía
        tester.emulateSavedInstanceStateRestore()  // girar: siguen abiertas y con lo elegido (rememberSaveable)
        rule.waitForIdle()
        rule.onAllNodesWithText("2")[0].assertIsSelected()
        rule.onAllNodesWithText("4")[1].assertIsSelected()
        tocar("Ajustar hoy")
        assertEquals(Readiness(2, 4, 3), app.todayScreen().readinessAnswers)
        existe("Tus respuestas, de 1 (mal) a 5 (bien): sueño 2, energía 4 y agujetas 3.", parte = true)
        // «Cambiar mis respuestas» empieza en lo respondido (UX-R03A-012); «Cancelar» cierra sin guardar
        tocar("Cambiar mis respuestas")
        rule.onAllNodesWithText("2")[0].assertIsSelected()
        rule.onAllNodesWithText("4")[1].assertIsSelected()
        tocar("Cancelar")
        existe("Cambiar mis respuestas")
    }

    // ---------------------------------------------------------------- P2 · cada widget abre su sitio

    @Test fun elTituloDeCadaWidgetAbreSuSitioYElAtrasVuelveAHoyEnUnPaso() {
        abrir(cuenta().apply { addWidget("sleep", false); addWidget("weight", false) })
        // «Esta semana»: el Calendario con hoy (el de la cuenta, no el del sistema) elegido, aunque antes se eligiera otro día
        pestana("Calendario").performClick(); tocar("18")
        assertEquals(0, cuantos(dateLabel(hoy)))
        pestana("Hoy").performClick()
        tocar("Esta semana")
        pestana("Calendario").assertIsSelected()
        existe(dateLabel(hoy))
        atras()
        pestana("Hoy").assertIsSelected()
        // Sin datos de sueño, a la conexión (Health Connect): el atrás vuelve a Hoy sin pasar por Ajustes (regla K9)
        tocar("Sueño")
        rule.onNodeWithContentDescription("Volver a Hoy").assertExists()
        atras()
        pestana("Hoy").assertIsSelected()
        tocar("Peso")
        existe("Tus medidas")
        atras()
        pestana("Hoy").assertIsSelected()
        // Mantener pulsado abre el menú y, al soltar, no abre además su sitio
        rule.onNodeWithText("Sueño").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        existe("Quitar de Hoy")
        pestana("Hoy").assertIsSelected()
    }

    @Test fun conDatosElWidgetAbreSuMetricaDesplegadaYALaVista() {
        val app = cuenta().apply {
            val dia = LocalDate(2026, 11, 16)
            importHealth(HealthSnapshot("Health Connect", (0 until 60).map { d ->
                DailyHealth(dia.minus(d, DateTimeUnit.DAY).toString(), sleepMinutes = 420.0 + d % 30, hrv = 50.0 + d % 9,
                    restingHr = 52.0 + d % 4, steps = 8000.0 + 100 * (d % 10))
            }, emptyList(), hoy))
            addWidget("sleep", false)
        }
        abrir(app)
        tocar("Sueño")
        pestana("Progreso").assertIsSelected()
        rule.onNodeWithText(app.progress().metrics.first { it.key == "sleep" }.explanation).assertIsDisplayed()
        atras()
        pestana("Hoy").assertIsSelected()
    }

    // ---------------------------------------------------------------- P4 · mover en una hoja, con «Intercambiar»

    @Test fun moverAbreLaHojaEIntercambiarSeDeshace() {
        val app = cuenta()
        // Una sesión de hoy con otra del mismo hueco más adelante en la semana
        val (i, item, dia) = app.todayScreen().day.items.withIndex().firstNotNullOf { (i, it) ->
            app.moveSheet(hoy, it.slot).days.firstOrNull { d -> d.action == MOVE_SWAP }?.let { d -> Triple(i, it, d) }
        }
        abrir(app)
        tocar("Detalles", i)
        tocar("Moverla a otro día")
        existe("Mover «${item.title}»")
        existe("Lunes 23 y después")  // lo que no se puede elegir, sin botón y con su motivo
        rule.onNodeWithContentDescription("Intercambiar: ${dia.day}").performScrollTo().performClick()
        rule.waitForIdle()
        existe("${SPORT_LABEL[item.sport]}: intercambiada con la del ", parte = true)
        assertEquals(2, app.data.moves.size)
        tocar("Deshacer")
        assertTrue(app.data.moves.isEmpty())
    }

    // ---------------------------------------------------------------- P7 · enviar al reloj y una sola invitación

    @Test fun enviarAlRelojEstaEnLaTarjetaDeHoyYDiceEnviando() {
        val datos = Memoria()
        val secretos = Memoria()
        cuenta(datos)
        // intervals.icu vinculado como lo deja finishIntervals: el atleta en los datos y el token en el almacén seguro
        val guardado = Json.parseToJsonElement(datos.read("brivel.data")!!).jsonObject
        datos.write("brivel.data", JsonObject(guardado + ("intervalsAthlete" to JsonPrimitive("i1"))).toString())
        secretos.write("intervals.token", "tok")
        val red = CompletableDeferred<Unit>()
        val app = cuenta(datos, secretos, MockEngine { red.await(); respondError(HttpStatusCode.ServiceUnavailable) })
        assertEquals("intervals.icu", app.watchRoute)
        abrir(app)
        assertEquals(0, cuantos(CONNECT_TITLE))  // con algo conectado no se invita a conectar
        tocar("Enviar al reloj")  // en la tarjeta de Hoy, sin abrir el detalle (T5: 1 toque)
        existe("Enviando…")
        assertEquals(0, rule.onAllNodes(isDialog()).fetchSemanticsNodes().size)  // un solo destino: sin preguntar
        tocar("Enviando…")  // otro toque no envía otra vez
        assertEquals(1, cuantos("Enviando…"))
        red.complete(Unit)
        rule.waitUntil(5_000) { cuantos("Enviando…") == 0 }
        assertTrue(cuantos("Enviar al reloj") > 0)
    }

    @Test fun laInvitacionSaleUnaVezSeCierraYQuedaLaLineaDelDetalle() {
        val datos = Memoria()
        var app by mutableStateOf(cuenta(datos))
        rule.setContent { BrivelTheme { key(app) { Root(app) } } }
        rule.waitForIdle()
        assertEquals(1, cuantos(CONNECT_TITLE))
        tocar(CONNECT_ACTION)  // a Health Connect, en Ajustes; el atrás vuelve a Hoy
        rule.onNodeWithContentDescription("Volver a Hoy").assertExists()
        atras()
        tocar("Detalles")
        assertEquals(0, cuantos(CONNECT_LINE))  // con la invitación a la vista, no hay otra
        atras()
        tocar("Cerrar")
        assertEquals(0, cuantos(CONNECT_TITLE))
        app = cuenta(datos)  // la app, otra vez: sigue cerrada
        rule.waitForIdle()
        assertEquals(0, cuantos(CONNECT_TITLE))
        tocar("Detalles")
        tocar(CONNECT_LINE)  // cerrada, la línea del detalle es el camino fijo
        rule.onNodeWithContentDescription("Volver a Hoy").assertExists()
    }

    // ---------------------------------------------------------------- capturas (build/verificacion/hoy-calendario/)

    private fun captura(nombre: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(File("build/verificacion/hoy-calendario").apply { mkdirs() }, "$nombre.png").path)
    }

    /** Lo que no cabe en la primera pantalla: la invitación y los widgets y, con letra al doble, el check-in bajo la sesión. */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun capturasDeHoyMasAbajo() {
        abrir(cuenta().apply { addWidget("sleep", false); addWidget("hrv", false) })
        rule.onNodeWithText(CONNECT_TITLE).performScrollTo()
        captura("hoy-invitacion")
        rule.onNodeWithText("Variabilidad del pulso").performScrollTo()
        captura("hoy-widgets")
        tocar("¿Cómo has dormido? 3 preguntas")
        captura("hoy-preguntas")
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun capturaDeHoyConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        abrir(cuenta())
        rule.onNodeWithText("¿Cómo has dormido? 3 preguntas").performScrollTo()
        captura("hoy-letra-2-preguntas")
        rule.onNodeWithText(CONNECT_TITLE).performScrollTo()
        captura("hoy-letra-2-invitacion")
    }

    // ---------------------------------------------------------------- decisión 10 · el plan entero en su pantalla

    @Test fun laSemanaDelDiaElegidoSaleDebajoDelMesYSeMueveDesdeElla() {
        val app = cuenta()
        abrir(app)
        pestana("Calendario").performClick()
        rule.waitForIdle()
        val week = app.calendarWeek(java.time.LocalDate.now().toString())  // el Calendario se abre en el día del móvil
        existe(week.title)
        val d = week.days.first { x -> x.sessions.any { it.movable } }
        val s = d.sessions.first { it.movable }
        rule.onNodeWithContentDescription("Mover ${s.title}, ${d.spoken}").performScrollTo().performClick()
        rule.waitForIdle()
        existe(app.moveSheet(d.date, s.slot!!).title)
    }

    @Test fun elPlanEnteroSeAbreEnSuPantallaYElAtrasVuelveAlMes() {
        abrir(cuenta())
        pestana("Calendario").performClick()
        tocar("El plan entero")
        existe("Las semanas que vienen se ajustan a lo que vayas haciendo.")
        rule.onNodeWithContentDescription("Volver").assertExists()
        atras()
        pestana("Calendario").assertIsSelected()
        existe("El plan entero")
    }
}
