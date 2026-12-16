package app.brivel.android

import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.brivel.app.BrivelApp
import app.brivel.app.GoalKind
import app.brivel.app.PERMISSION_OPEN_SETTINGS
import app.brivel.app.UserProfile
import app.brivel.sync.SYNC_REJOIN_ACTION
import app.brivel.sync.SYNC_UNLINKED
import com.github.takahirom.roborazzi.captureRoboImage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// UX T6 (P8, P9, P10, P12) en Android, como web/e2e/errores.spec.ts: el aviso del 401 con «Unirlo» que abre la pantalla de
// unirse, el código agrupado de tres en tres, la medida con su error junto al campo y el permiso negado con salida. Los
// textos son los del núcleo. Capturas a 360 dp y a 320 dp con letra 2,0 en build/verificacion/t6/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class T6Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Un servidor de juguete: sin copia, deja crearla; con `caido401`, responde como si el token ya no valiera. */
    private var caido401 = false
    private val servidor = MockEngine { request ->
        when {
            caido401 -> respond("""{"error":"Falta el token de sincronización o no es válido"}""", HttpStatusCode.Unauthorized,
                headersOf(HttpHeaders.ContentType, "application/json"))
            request.method == HttpMethod.Get -> respond("", HttpStatusCode.NotFound)
            else -> respond("", HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"1\""))
        }
    }

    private fun cuenta() = BrivelApp(Memoria(), Memoria(), { LocalDate(2026, 11, 16) }, servidor).apply {
        saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running"),
            days = mapOf("MON" to 60, "WED" to 45, "SAT" to 90)))
        setGoal(GoalKind.FITNESS)
    }

    private fun captura(tamano: String, nombre: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(File("build/verificacion/t6/$tamano").apply { mkdirs() }, "$nombre.png").path)
    }

    private fun tocar(texto: String) {
        val nodo = rule.onAllNodesWithText(texto).onFirst()
        runCatching { nodo.performScrollTo() }
        nodo.performClick()
        rule.waitForIdle()
    }

    private fun textos() = rule.onAllNodesWithText("", substring = true).fetchSemanticsNodes()
        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }

    // ---- P8: el 401 al sincronizar, con «Unirlo»

    private fun avisoDel401(tamano: String) {
        val app = cuenta()
        runBlocking { app.createSync() }  // ya sincroniza; después el servidor deja de reconocer el token
        caido401 = true
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        tocar("Perfil")
        rule.onNodeWithContentDescription("Ajustes").performClick()
        tocar("Otros dispositivos")
        tocar("Sincronizar ahora")
        // La sincronización es asíncrona: el aviso llega cuando responde el servidor, no al soltar el botón
        rule.waitUntil(10_000) { rule.onAllNodesWithText(SYNC_UNLINKED).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(SYNC_UNLINKED).assertIsDisplayed()
        rule.onNodeWithText(SYNC_REJOIN_ACTION).assertIsDisplayed()
        captura(tamano, "aviso-unirlo")
        // Con acción dura 10 s (regla de T2); a los 4 s sigue
        rule.mainClock.advanceTimeBy(5_000); rule.waitForIdle()
        rule.onNodeWithText(SYNC_UNLINKED).assertIsDisplayed()
        tocar(SYNC_REJOIN_ACTION)
        // «Unirlo» lleva a la pantalla de unirse con el código, aunque el móvil aún guarde el código viejo
        rule.onNodeWithText("Unirse con un código").assertIsDisplayed()
        rule.onNodeWithText("Código del otro dispositivo").assertIsDisplayed()
        assertTrue("Sincronización activada" !in textos())
        captura(tamano, "unirse")
    }

    @Test fun elAvisoDel401LlevaUnirloYAbreLaPantallaDeUnirse() = avisoDel401("360dp")

    // ---- P9: el código, de tres en tres mientras se escribe, en mayúsculas y sin espacios hacia el núcleo

    @Test fun elCodigoSeAgrupaDeTresEnTres() {
        assertEquals("ABC DEF G", grouped(typedCode(" abc de\nf g")))
        assertEquals("ABCDEFG", typedCode("abc def g"))
        val app = cuenta()
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        tocar("Perfil")
        rule.onNodeWithContentDescription("Ajustes").performClick()
        tocar("Otros dispositivos")
        tocar("Tengo un código")
        rule.onNodeWithText("Código del otro dispositivo").performTextInput("abcdefg")
        rule.waitForIdle()
        rule.onNodeWithText("ABC DEF G").assertIsDisplayed()
        captura("360dp", "codigo-agrupado")
    }

    // ---- P10: «Tus medidas», con Hecho en el teclado y el error junto al campo

    private fun medidaConError(tamano: String) {
        val app = cuenta()
        rule.setContent { BrivelTheme { Root(app, opening = Opening("progreso/measures")) } }
        rule.waitForIdle()
        rule.onNodeWithText("entre 20 y 400 kg").assertIsDisplayed()  // la ayuda, del núcleo, debajo del campo
        rule.onNodeWithText("Valor (kg)").performTextInput("5")
        rule.onNodeWithText("Valor (kg)").performImeAction()  // «Hecho» del teclado apunta
        rule.waitForIdle()
        rule.onNodeWithText("Peso: entre 20 y 400 kg").assertIsDisplayed()  // el error, junto al campo
        assertTrue(textos().none { it == "Medida apuntada" })  // y no en el aviso
        rule.onNodeWithText("Valor (kg)").assertIsFocused()  // el foco vuelve al campo
        captura(tamano, "medida-error")
    }

    @Test fun laMedidaFueraDeRangoMuestraElErrorJuntoAlCampo() = medidaConError("360dp")

    @Test fun laMedidaSeApuntaConHechoDelTeclado() {
        val app = cuenta()
        rule.setContent { BrivelTheme { Root(app, opening = Opening("progreso/measures")) } }
        rule.waitForIdle()
        rule.onNodeWithText("Valor (kg)").performTextInput("72,5")
        rule.onNodeWithText("Valor (kg)").performImeAction()
        rule.waitForIdle()
        rule.onNodeWithText("Medida apuntada").assertIsDisplayed()
        assertEquals(72.5, app.screenMeasureValue())
    }

    private fun BrivelApp.screenMeasureValue() = data.measurements.last().value

    // ---- P12: la salida de los permisos

    @Test fun lasNotificacionesDenegadasAbrenLosAjustesDeBrivel() {
        openNotificationSettings(rule.activity)
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.action)
        assertEquals(rule.activity.packageName, intent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("Abrir ajustes", PERMISSION_OPEN_SETTINGS)
    }

    @Test fun healthConnectSinInstalarLlevaAGooglePlay() {
        installHealthConnect(rule.activity)
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("market://details?id=com.google.android.apps.healthdata", intent.dataString)
    }

    // ---- Capturas a 320 dp con la letra al doble, el peor caso

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun capturasA320ConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        avisoDel401("320dp-letra-2")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun medidaA320ConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        medidaConError("320dp-letra-2")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun codigoA320ConLetraAlDoble() {
        RuntimeEnvironment.setFontScale(2f)
        val app = cuenta()
        rule.setContent { BrivelTheme { Root(app) } }
        rule.waitForIdle()
        tocar("Perfil")
        rule.onNodeWithContentDescription("Ajustes").performClick()
        tocar("Otros dispositivos")
        tocar("Tengo un código")
        rule.onNodeWithText("Código del otro dispositivo").performTextInput("abcdefghjk")
        captura("320dp-letra-2", "codigo-agrupado")
    }
}
