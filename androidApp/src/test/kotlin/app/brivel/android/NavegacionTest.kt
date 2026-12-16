package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.Routine
import app.brivel.app.RoutineExercise
import app.brivel.app.UserProfile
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Estado y atrás de Android (auditoría UX del 2026-12-03, UX-R10a-001…011 y 021): lo que no sobrevivía a girar, al modo
// oscuro, a la letra o a que el sistema cierre la app, y el atrás que salía de la app fuera de Hoy. Root de verdad en la
// JVM con Robolectric; StateRestorationTester guarda y restaura el estado como al recrear la actividad.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class NavegacionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun cuenta(conPlan: Boolean = true) =
        BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }).apply {
            if (conPlan) {
                saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
                    days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
                setGoal(GoalKind.FITNESS)
            }
        }

    private fun abrir(app: BrivelApp, opening: Opening? = null) = StateRestorationTester(rule).apply {
        setContent { BrivelTheme { Root(app, opening = opening) } }
        rule.waitForIdle()
    }

    private fun pestana(nombre: String) = rule.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    private fun tocar(texto: String) {
        val nodo = rule.onAllNodesWithText(texto).onFirst()
        runCatching { nodo.performScrollTo() }  // fuera de una lista con desplazamiento ya está a la vista
        nodo.performClick()
        rule.waitForIdle()
    }
    private fun existe(texto: String) = rule.onAllNodesWithText(texto).onFirst().assertExists()
    private fun atras() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** Todo el texto a la vista, también lo escrito en los campos y lo que hay en hojas y diálogos. */
    private fun textos(): List<String> = rule.onAllNodes(SemanticsMatcher("con texto") {
        it.config.getOrNull(SemanticsProperties.Text) != null || it.config.getOrNull(SemanticsProperties.EditableText) != null
    }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
    }.filter { it != "Drag handle" }  // el asa de la hoja de Material se anuncia o no según cómo se abrió: no es contenido

    /** Girar (o que el sistema cierre la app y la vuelva a abrir) no cambia lo que se ve. */
    private fun StateRestorationTester.girar() {
        val antes = textos()
        emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(antes, textos())
    }

    // ---------------------------------------------------------------- restauración (UX-R10a-001 a 005)

    @Test fun girarConservaLaSubpantalla() {
        val tester = abrir(cuenta())
        tocar("Detalles ›")
        tester.girar()
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza")
        tester.girar()
        pestana("Progreso").performClick(); tocar("Tus medidas")
        rule.onNode(hasSetTextAction()).performTextInput("72")
        tester.girar()
        pestana("Perfil").performClick(); rule.onNodeWithContentDescription("Ajustes").performClick(); tocar("Aviso de salud")
        tester.girar()
    }

    /** Cada hoja y formulario se guarda al girar sin cerrar la app (rememberSaveable falla con lo que no cabe en un Bundle). */
    @Test fun girarEnHojasYFormularios() {
        val tester = abrir(cuenta())
        tocar("Responder 3 preguntas")
        tester.girar()
        pestana("Calendario").performClick(); rule.onNodeWithContentDescription("Mes siguiente").performClick()
        tester.girar()
        pestana("Entrenar").performClick(); tocar("Sesiones"); tocar("Nueva sesión")
        tester.girar()
        androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()  // sin cambios, cierra sin preguntar
        atras(); tocar("Biblioteca de ejercicios")
        rule.onNode(hasSetTextAction()).performTextInput("remo")
        tester.girar()
        pestana("Progreso").performClick(); tocar("Editar")
        tester.girar()
        androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()
        pestana("Perfil").performClick(); tocar("Zapatillas y bicis"); tocar("Añadir zapatillas o bici")
        tester.girar()
        androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()
        atras(); rule.onNodeWithContentDescription("Ajustes").performClick(); tocar("Otros dispositivos")
        tester.girar()
        atras(); tocar("Garmin Connect™")
        tester.girar()
    }

    /** UX-R11-005: con letra 2,0, las páginas de Ajustes se abrían tan desplazadas como la lista, sin título ni «‹». */
    @Test fun unaPaginaDeAjustesSeAbreArriba() {
        RuntimeEnvironment.setFontScale(2f)
        abrir(cuenta())
        pestana("Perfil").performClick(); rule.onNodeWithContentDescription("Ajustes").performClick()
        tocar("Aviso de salud")
        rule.onNodeWithContentDescription("Volver a Ajustes").assertIsDisplayed()
    }

    @Test fun cambiarDePestanaNoPierdeLaSubpantalla() {
        abrir(cuenta())
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza")
        pestana("Hoy").performClick(); pestana("Entrenar").performClick()
        existe("Nueva rutina")
    }

    @Test fun volverDeUnaSubpantallaDejaLaRaizComoEstaba() {
        abrir(cuenta())
        pestana("Perfil").performClick(); tocar("Deportes")
        existe("Bici")  // solo se ve con «Deportes» abierto (la fila cerrada dice «Correr»)
        tocar("Tu semana"); atras()
        existe("Bici")
    }

    @Test fun laBienvenidaSigueEnSuPreguntaYAtrasVuelveALaAnterior() {
        val tester = abrir(cuenta(conPlan = false))
        tocar("Empezar"); tocar("Cardio y salud"); tocar("Siguiente")
        existe("¿Qué deportes haces?")
        tester.girar()
        atras()
        existe("¿Cómo quieres usar Brivel?")
        rule.onNodeWithText("Cardio y salud").assertIsSelected()
    }

    @Test fun laSerieConservaElPesoAlGirar() {
        val app = cuenta()
        app.saveRoutine(Routine("", "Pierna", listOf(RoutineExercise("Sentadilla frontal con barra", 3, 8, 12)), emptyList(), since = ""))
        val tester = abrir(app)
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza"); tocar("Empezar «Pierna» hoy")
        // El peso se escribe en la tarjeta (decisión 1 de Gabriel): su campo lleva la etiqueta «kg»
        fun peso() = rule.onNode(hasSetTextAction() and hasContentDescription("kg")).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text
        repeat(2) { rule.onNodeWithContentDescription("Más peso").performScrollTo().performClick() }
        rule.waitForIdle()
        val antes = peso()
        assertTrue(!antes.isNullOrBlank(), "con dos toques en + hay peso escrito, y no «$antes»")
        tester.girar()
        assertEquals(antes, peso())  // lo ajustado con − y + sobrevive a girar (UX-R10a-003)
    }

    @Test fun unaRutinaAMedioSobreviveYNoSeDescartaSinPreguntar() {
        val tester = abrir(cuenta())
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza"); tocar("Nueva rutina")
        val nombre = rule.onNode(hasSetTextAction() and hasText("Nombre"))
        nombre.performTextInput("Pierna")
        tester.girar()
        // El editor es modal (decisión 6): el atrás pregunta y «Seguir editando» lo deja como estaba
        atras()
        tocar("Seguir editando")
        existe("Pierna")
        tocar("Cancelar")
        tocar("Descartar")
        assertEquals(0, rule.onAllNodesWithText("Pierna").fetchSemanticsNodes().size)
        existe("Nueva rutina")  // de vuelta en Rutinas
    }

    // ---------------------------------------------------------------- atrás (UX-R10a-006 a 010)

    @Test fun enHoyElAtrasEsDelSistema() {
        abrir(cuenta())
        // Sin nada que cerrar, el atrás es del sistema: sale de la app con su animación de atrás predictivo
        assertFalse(rule.runOnIdle { rule.activity.onBackPressedDispatcher.hasEnabledCallbacks() })
    }

    @Test fun atrasEnOtraPestanaVuelveAHoy() {
        abrir(cuenta())
        pestana("Calendario").performClick()
        atras()
        pestana("Hoy").assertIsSelected()
    }

    @Test fun atrasCierraLaSubpantallaYLuegoVaAHoy() {
        abrir(cuenta())
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza")
        atras()
        existe("Por tu cuenta")
        atras()
        pestana("Hoy").assertIsSelected()
    }

    @Test fun irAAjustesDesdeProgresoVuelveAProgreso() {
        abrir(cuenta())
        pestana("Progreso").performClick(); tocar("Ir a Ajustes")
        existe("Exportar mis datos")
        atras()
        pestana("Progreso").assertIsSelected()
    }

    @Test fun tocarLaPestanaActivaVuelveASuRaiz() {
        abrir(cuenta())
        pestana("Entrenar").performClick(); tocar("Rutinas de fuerza")
        pestana("Entrenar").performClick()
        existe("Por tu cuenta")
    }

    @Test fun cambiarObjetivoSeCancelaSinPerderlo() {
        val app = cuenta()
        abrir(app)
        pestana("Perfil").performClick(); tocar("Objetivo"); tocar("Cambiar objetivo")
        existe("¿Cómo quieres usar Brivel?")
        atras()
        assertEquals(GoalKind.FITNESS, app.data.goal?.kind)
        existe("Cambiar objetivo")
    }

    /** Decisión 7 (2026-12-09): el objetivo vive en Perfil › Objetivo; su línea en Hoy lleva allí y atrás vuelve a Hoy. */
    @Test fun laLineaDelObjetivoEnHoyLlevaAPerfil() {
        val app = cuenta()
        abrir(app)
        tocar(app.todayScreen().goalLine!!)
        existe("Cambiar objetivo")
        pestana("Perfil").assertIsSelected()
        atras()
        pestana("Hoy").assertIsSelected()
    }

    /** Decisión 8 (2026-12-09): «Borrar mis datos» en Ajustes › Tus datos, con la confirmación común del núcleo. */
    @Test fun borrarMisDatosEstaEnAjustes() {
        val app = cuenta()
        abrir(app)
        pestana("Perfil").performClick(); rule.onNodeWithContentDescription("Ajustes").performClick()
        tocar("Borrar mis datos")
        existe("¿Borrar todos tus datos?")
        existe(app.deleteAllText("móvil"))
    }

    @Test fun quieroUnPlanSinPlanSeCancelaSinPortada() {
        val app = cuenta(conPlan = false).apply { startWithoutPlan(1990) }
        abrir(app)
        tocar("Quiero un plan de Brivel")
        existe("¿Cómo quieres usar Brivel?")  // la pregunta, como en la web y en iOS: sin la portada (R3c P1)
        assertEquals(0, rule.onAllNodesWithText("Empezar").fetchSemanticsNodes().size)
        atras()
        assertEquals(GoalKind.OWN, app.data.goal?.kind)
        existe("Quiero un plan de Brivel")
    }

    @Test fun atrasTerminaDeOrdenarLosWidgets() {
        abrir(cuenta())
        rule.onAllNodesWithContentDescription("Opciones de", substring = true).onFirst().performScrollTo().performClick()
        tocar("Ordenar los widgets")
        existe("Listo")
        atras()
        existe("Añadir a Hoy")
    }

    @Test fun crearMiRutinaDesdeHoyAbreElEditorYAtrasVuelveAHoy() {
        val app = cuenta(conPlan = false).apply { startWithoutPlan(1990) }
        abrir(app)
        tocar("Crear mi rutina")  // el editor, no Entrenar: dos toques menos (R3b C3)
        existe("Nueva rutina")
        existe("Qué días la haces")
        atras()  // sin cambios, cierra sin preguntar
        pestana("Hoy").assertIsSelected()
        existe("Crear mi rutina")
    }

    /** Los destinos de los widgets de Hoy (WidgetView.target, R3a P2): cada uno en su pantalla y, atrás, a Hoy en un paso (K9). */
    @Test fun cadaDireccionDeLaWebAbreSuPantallaYVuelveEnUnPaso() {
        for ((ruta, tab, page) in listOf(
            Triple("/calendario/2026-11-16", Tab.CALENDARIO, "2026-11-16"),
            Triple("/progreso/cuerpo/hrv", Tab.PROGRESO, "body/hrv"),
            Triple("/progreso/carga", Tab.PROGRESO, "load"),
            Triple("/progreso/medidas", Tab.PROGRESO, "measures"),
            Triple("/progreso/medallas", Tab.PROGRESO, "medals"),
            Triple("/perfil/objetivo", Tab.PERFIL, "goal"),
            Triple("/perfil/ajustes/salud", Tab.PERFIL, "settings/health"),
            Triple("/perfil/ajustes/intervals", Tab.PERFIL, "settings/intervals"),
        )) {
            val nav = Nav()
            nav.openWeb(ruta)
            assertEquals(tab to page, nav.tab to nav.page(), ruta)
            nav.back()
            assertEquals(Tab.HOY to null, nav.tab to nav.page(tab), ruta)
        }
        // Lo abierto después dentro de esa pestaña vuelve primero a lo que se abrió desde Hoy
        val nav = Nav()
        nav.openWeb("/progreso/cuerpo/sleep")
        nav.open(Tab.PROGRESO, "medals")
        nav.back()
        assertEquals("body/sleep", nav.page())
        nav.back()
        assertEquals(Tab.HOY, nav.tab)
        // Y Ajustes › página, abierta paso a paso desde Progreso, sigue volviendo por Ajustes
        val ajustes = Nav(Tab.PROGRESO)
        ajustes.open(Tab.PERFIL, "settings")
        ajustes.open(Tab.PERFIL, "settings/health")
        ajustes.back()
        assertEquals("settings", ajustes.page())
        ajustes.back()
        assertEquals(Tab.PROGRESO, ajustes.tab)
    }

    /** Los vacíos de los widgets de Hoy se pulsan (R8 §P8, UX-R02-012): el peso abre «Tus medidas» y el reloj, su conexión. */
    @Test fun elVacioDelPesoAbreTusMedidasYElDelRelojSuConexion() {
        val app = cuenta().apply { addWidget("weight", false); addWidget("sleep", false) }
        abrir(app)
        existe("Apunta tu peso")
        existe("Conecta Health Connect o tu reloj")
        assertEquals(0, rule.onAllNodesWithText("en Progreso", substring = true).fetchSemanticsNodes().size)
        tocar("Conecta Health Connect o tu reloj")
        existe("Health Connect")
        atras()
        pestana("Hoy").assertIsSelected()
        tocar("Apunta tu peso")
        pestana("Progreso").assertIsSelected()
        existe("Tus medidas")
        atras()
        pestana("Hoy").assertIsSelected()
    }

    @Test fun laNotificacionDeGrabarAbreGrabar() {
        abrir(cuenta(), Opening("entrenar/record"))
        pestana("Entrenar").assertIsSelected()
        existe("Grabar con GPS")
        atras()
        pestana("Hoy").assertIsSelected()
    }
}
