package app.brivel.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.brivel.app.BrivelApp
import app.brivel.app.DailyHealth
import app.brivel.app.GoalKind
import app.brivel.app.HealthSnapshot
import app.brivel.app.UserProfile
import app.brivel.app.Workout
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * Lo que aparece al pulsar algo sale junto a lo pulsado, como web/e2e/aparece.spec.ts: nada de lo que ya estaba queda en medio.
 * Nació de «Preparar una carrera», cuyo formulario salía tres tarjetas más abajo (Gabriel, 2026-12-31: «no es la primera vez
 * que tengo que decírtelo»). La pantalla mide 6.000 dp para que quepa entera y todo tenga su sitio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h6000dp-mdpi")
class ApareceTest {
    @get:Rule val rule = createComposeRule()
    private val hoy = LocalDate(2026, 11, 16)

    private val pantallas: List<Pair<String, () -> Unit>> = listOf(
        "hoy" to { },
        "detalle" to { rule.onAllNodesWithText("Detalles").onFirst().performScrollTo().performClick() },
        "calendario" to { tocar("Calendario") },
        "entrenar" to { tocar("Entrenar") },
        "progreso" to { tocar("Progreso") },
        "medallas" to { tocar("Progreso"); rule.waitForIdle(); rule.onAllNodesWithText("Medallas").fetchSemanticsNodes().size.let { rule.onAllNodesWithText("Medallas")[it - 1].performClick() } },
        "medidas" to { tocar("Progreso"); rule.waitForIdle(); tocar("Tus medidas") },
        "perfil" to { tocar("Perfil") },
        "ajustes" to { tocar("Perfil"); rule.waitForIdle(); rule.onNodeWithContentDescription("Ajustes").performClick() },
        "otros dispositivos" to { tocar("Perfil"); rule.waitForIdle(); rule.onNodeWithContentDescription("Ajustes").performClick(); rule.waitForIdle(); tocar("Otros dispositivos") },
        "objetivo" to { tocar("Perfil"); rule.waitForIdle(); tocar("Objetivo"); rule.waitForIdle(); tocar("Cambiar objetivo") },
        "serie" to { rule.onAllNodesWithText("Entrenar ahora").onFirst().performScrollTo().performClick() },
        "ya hecha" to { rule.onAllNodesWithText("Ya la he hecho").onFirst().performScrollTo().performClick() },
    )

    private fun tocar(texto: String) = rule.onNodeWithText(texto).performClick()

    // Lo que sale de la app: permisos, archivos, el navegador
    private val fuera = Regex("Exportar|Importar|Grabar|Conectar|Ir a Garmin|Recordatorio|Avisarme|Política|Términos|Código fuente|Enviar|^Terminar|Serie hecha")

    // A propósito: elegir un día enseña ese día debajo de su semana (opción C de Gabriel, 2026-12-30) y «Editar» cambia toda la pantalla
    private val elige = Regex("^(Editar$|Mes |\\d+( Hecha)?$|(Lunes|Martes|Miércoles|Jueves|Viernes|Sábado|Domingo) )")

    private fun datos() = Memoria().also { m ->
        BrivelApp(m, Memoria(), { hoy }).run {
            saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"), days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
            setGoal(GoalKind.FITNESS)
            importHealth(HealthSnapshot("Health Connect", (1..90).map { DailyHealth(hoy.minus(DatePeriod(days = it)).toString(), 420.0 + it % 40, 55.0 + it % 7, 52.0, 72.0, 9000.0, 48.0) },
                (1..40).map { Workout("w$it", "running", "${hoy.minus(DatePeriod(days = 2 * it))}T07:00:00", 45.0, 145.0, 172.0, listOf(300.0, 1200.0, 900.0, 300.0, 200.0, 100.0, 0.0), 9000.0) }, hoy.toString()))
        }
    }

    private fun encima(n: SemanticsNode) = generateSequence(n) { it.parent }.last().id
    private fun texto(n: SemanticsNode): String = ((n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) +
        (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + n.children.map(::texto)).joinToString(" ").trim()
    private fun textos() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
    private fun controles() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        .filter { SemanticsProperties.Disabled !in it.config }.let { todos ->
            val arriba = rule.onAllNodes(isRoot()).fetchSemanticsNodes().map { it.id }.last { r -> todos.any { encima(it) == r } }
            todos.filter { encima(it) == arriba }
        }

    @Test fun enHoyYCalendario() = recorrer(pantallas.subList(0, 4))
    @Test fun enProgresoYPerfil() = recorrer(pantallas.subList(4, 8))
    @Test fun enAjustesObjetivoYFuerza() = recorrer(pantallas.subList(8, pantallas.size))

    private fun recorrer(pantallas: List<Pair<String, () -> Unit>>) {
        val guardado = datos()
        var vuelta by mutableIntStateOf(0)
        lateinit var app: BrivelApp
        fun nueva() { app = BrivelApp(Memoria().also { m -> m.write("brivel.data", guardado.read("brivel.data")) }, Memoria(), { hoy }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }) }
        nueva()
        rule.setContent { BrivelTheme { key(vuelta) { Root(app) } } }
        val lejos = linkedSetOf<String>()
        var pulsados = 0
        for ((id, llegar) in pantallas) {
            var n = 0
            while (n < 60) {
                rule.runOnUiThread { nueva(); vuelta++ }
                rule.waitForIdle(); llegar(); rule.waitForIdle()
                val control = controles().getOrNull(n++) ?: break
                val nombre = texto(control).take(50)
                if (fuera.containsMatchIn(nombre) || elige.containsMatchIn(nombre)) continue
                val ventana = encima(control)
                val antes = textos().filter { encima(it) == ventana }.map { it.id }.toSet()
                val caja = control.boundsInRoot
                rule.runOnUiThread { control.config[SemanticsActions.OnClick].action?.invoke() }
                rule.waitForIdle()
                pulsados++
                if (controles().none { it.id == control.id }) continue  // otra pantalla, o una hoja encima
                val ahora = textos().filter { encima(it) == ventana }
                val nuevos = ahora.filter { it.id !in antes && it.boundsInRoot.top >= caja.bottom - 1 }
                val primero = nuevos.minByOrNull { it.boundsInRoot.top } ?: continue
                if (antes.count { a -> ahora.none { it.id == a } } >= nuevos.size) continue  // un contenido por otro (el mes)
                val enMedio = ahora.filter { it.id in antes && it.boundsInRoot.top >= caja.bottom - 1 && it.boundsInRoot.bottom <= primero.boundsInRoot.top + 1 }
                if (enMedio.isNotEmpty()) lejos += "$id: al pulsar «$nombre» aparece «${texto(primero).take(40)}» detrás de «${enMedio.take(3).joinToString(" · ") { texto(it).take(30) }}»"
            }
        }
        check(pulsados > 15) { "solo $pulsados controles: así no prueba nada" }
        assertEquals(emptyList(), lejos.toList())
    }
}
