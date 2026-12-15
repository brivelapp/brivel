package app.brivel.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// UX T2, «m-aviso-android»: la hoja de abajo es otra ventana y el SnackbarHost del Scaffold raíz queda debajo de ella (y
// del teclado): el aviso con «Deshacer» de la decisión 1 no se veía. Ahora la hoja pinta el suyo (Sheet, NoticeHost). Aquí
// el aviso se da por visible si está en la ventana de la hoja (la misma raíz que su contenido) y no queda bajo el teclado.
// Capturas en build/verificacion/aviso-hoja/.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class AvisoHojaTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var avisos: Notices
    private var hecho by mutableStateOf(false)
    private lateinit var vista: android.view.View

    private fun abrir(letra: Float = 1f) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, letra)) {
                BrivelTheme(dark = false) {
                    val scope = rememberCoroutineScope()
                    avisos = remember { Notices(scope) }
                    CompositionLocalProvider(LocalNotices provides avisos) {
                        Scaffold(snackbarHost = { NoticeHost(avisos) }) {
                            Box(androidx.compose.ui.Modifier.fillMaxSize())
                            Sheet({}) {
                                vista = LocalView.current
                                Text("Contenido de la hoja")
                                BasicTextField("", {})
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { avisos.show("Sesión movida", "Deshacer") { hecho = true } }
        rule.waitForIdle()
    }

    private fun captura(nombre: String) = rule.onRoot().captureRoboImage(File(File("build/verificacion/aviso-hoja").apply { mkdirs() }, "$nombre.png").path)

    /** El aviso está en la ventana de la hoja, no en la del Scaffold que queda debajo. */
    private fun enLaHoja() {
        val hoja = rule.onNodeWithText("Contenido de la hoja").fetchSemanticsNode().root
        val aviso = rule.onNodeWithText("Deshacer").assertIsDisplayed().fetchSemanticsNode().root
        assertNotNull(hoja)
        assertTrue(hoja === aviso, "«Deshacer» no está en la ventana de la hoja")
    }

    @Test fun conUnaHojaAbiertaElAvisoSeVeYSeDeshace() {
        abrir()
        enLaHoja()
        captura("hoja-360")
        rule.onNodeWithText("Deshacer").performClick()
        assertTrue(hecho)
    }

    @Test fun conElTecladoElAvisoQuedaPorEncima() {
        abrir()
        val alto = 300
        val antes = rule.onNodeWithText("Deshacer").fetchSemanticsNode().boundsInRoot.bottom
        rule.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(vista, WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, alto))
                .setVisible(WindowInsetsCompat.Type.ime(), true).build())
        }
        rule.waitForIdle()
        enLaHoja()
        val abajo = rule.onNodeWithText("Deshacer").fetchSemanticsNode().boundsInRoot.bottom
        val ventana = rule.onNodeWithText("Contenido de la hoja").fetchSemanticsNode().root!!.semanticsOwner.rootSemanticsNode.size.height
        assertTrue(abajo <= antes - alto && abajo <= ventana - alto, "«Deshacer» ($abajo) queda bajo el teclado (ventana $ventana, teclado $alto)")
        captura("hoja-teclado")
    }

    @Config(sdk = [36], qualifiers = "w320dp-h640dp-xxhdpi")
    @Test fun letraDobleEn320() {
        abrir(letra = 2f)
        enLaHoja()
        captura("hoja-2x")
    }
}
