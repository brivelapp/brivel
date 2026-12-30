package app.brivel.android

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.UserProfile
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random
import kotlin.test.fail

/**
 * Un mono, como web/e2e/mono.spec.ts: pulsa y escribe al azar por toda la app. Ninguna pantalla puede fallar, y lo guardado
 * tiene que poder abrirse después. MONO=<semilla> y PASOS=<n> para una sesión larga.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class MonoTest {
    @get:Rule val rule = createComposeRule()

    private val textos = listOf("", "0", "-5", "99999999999", "1e309", "NaN", "12,5", "٣", "🏃‍♀️🏃‍♀️", "a".repeat(3000), "2026-02-31", " ")
    // Lo que sale de la app: pide permisos, abre el selector de archivos o el navegador
    private val fuera = Regex("Exportar|Importar|Grabar|Empezar a grabar|Conectar|Elegir archivo|Ir a Garmin|Guardar una copia|Recordatorio|Avisarme|¿Quieres|política|Política|Términos|Código fuente|Enviar")

    @Test fun mono1() = suelta(1)
    @Test fun mono2() = suelta(2)
    @Test fun monoLargo() = System.getenv("MONO")?.toInt()?.let { suelta(it) } ?: Unit

    private fun textoDe(n: SemanticsNode): String = ((n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) +
        (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + n.children.map(::textoDe)).joinToString(" ").trim()

    private fun suelta(semilla: Int) {
        val rnd = Random(semilla)
        val datos = Memoria()
        val app = BrivelApp(datos, Memoria(), { LocalDate(2026, 11, 16) }, MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
            days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        app.setGoal(GoalKind.FITNESS)
        rule.setContent { BrivelTheme { Root(app) } }
        val pasos = ArrayDeque<String>()
        val distintos = mutableSetOf<String>()
        try {
            repeat(System.getenv("PASOS")?.toInt() ?: 80) {
                rule.waitForIdle()
                val todo = rule.onAllNodes(SemanticsMatcher("se pulsa o se escribe") {
                    SemanticsActions.OnClick in it.config || SemanticsActions.SetText in it.config
                }).fetchSemanticsNodes().filter { SemanticsProperties.Disabled !in it.config }.map { it to textoDe(it) }.filter { (_, t) -> !fuera.containsMatchIn(t) }
                // Con una hoja o un diálogo, solo lo de encima: la última ventana con algo que pulsar (la etiqueta de un asa no tiene)
                val ventanas = todo.groupBy { (n, _) -> generateSequence(n) { it.parent }.last().id }
                val arriba = rule.onAllNodes(isRoot()).fetchSemanticsNodes().mapNotNull { ventanas[it.id] }.lastOrNull()
                val (n, texto) = arriba?.randomOrNull(rnd) ?: return@repeat
                val escribir = n.config.getOrNull(SemanticsActions.SetText)?.action
                pasos += if (escribir != null) {
                    val v = textos.random(rnd)
                    rule.runOnUiThread { escribir(AnnotatedString(v)) }
                    "escribir «${v.take(20)}» en «${texto.take(30)}»"
                } else {
                    rule.runOnUiThread { n.config[SemanticsActions.OnClick].action?.invoke() }
                    "pulsar «${texto.take(40)}»"
                }
                distintos += pasos.last()
                if (pasos.size > 12) pasos.removeFirst()
            }
            rule.waitForIdle()
            println("Mono $semilla: ${distintos.size} cosas distintas")
            check(distintos.size > 15) { "se ha quedado parado: así no prueba nada" }
            BrivelApp(datos, Memoria(), { LocalDate(2026, 11, 16) }).run { todayScreen(); progress(); month(2026, 11); check(rescueText == null) { "lo guardado no se lee" } }
        } catch (e: Throwable) {
            fail("Semilla $semilla, tras: ${pasos.joinToString(" → ")}\n${e.stackTraceToString().take(3000)}")
        }
    }
}
