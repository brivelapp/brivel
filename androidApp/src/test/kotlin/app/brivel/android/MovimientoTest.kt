package app.brivel.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

// T8.3 (R4 §P-07): el cambio de subpantalla (Screens + SubScreen) se anima con movimiento y cambia de golpe con
// «reducir movimiento»; entre pestañas nunca se anima. El reloj de la prueba se para para ver el instante intermedio.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class MovimientoTest {
    @get:Rule val rule = createComposeRule()

    private var place by mutableStateOf(Place(Tab.ENTRENAR, null))

    private fun ir(a: Place) { rule.runOnUiThread { place = a; Snapshot.sendApplyNotifications() }; rule.mainClock.advanceTimeByFrame() }  // el reloj está parado: un cuadro para recomponer

    private fun montar(reduce: Boolean) {
        place = Place(Tab.ENTRENAR, null)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides reduce) {
                BrivelTheme {
                    Screens(place) { shown ->
                        if (shown.page == null) Column(Modifier.fillMaxSize()) { Text("Raíz de ${shown.tab}") }
                        else SubScreen("Sub ${shown.page}", back = { place = Place(shown.tab, null) }) { Text("Contenido ${shown.page}") }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(Motion.MEDIUM + 100L)
    }

    @Test fun conMovimientoLasDosPantallasConviven() {
        montar(reduce = false)
        ir(Place(Tab.ENTRENAR, "sessions"))
        rule.mainClock.advanceTimeBy(Motion.MEDIUM / 2L)
        rule.onNodeWithText("Raíz de ENTRENAR").assertIsDisplayed()  // la que se va, todavía
        rule.onNodeWithText("Sub sessions").assertIsDisplayed()  // la que llega
        rule.mainClock.advanceTimeBy(Motion.MEDIUM.toLong())
        rule.onNodeWithText("Raíz de ENTRENAR").assertDoesNotExist()
        rule.onNodeWithText("Contenido sessions").assertIsDisplayed()
    }

    @Test fun conReducirMovimientoCambiaDeGolpe() {
        montar(reduce = true)
        ir(Place(Tab.ENTRENAR, "sessions"))
        rule.mainClock.advanceTimeBy(Motion.PRESS.toLong())  // ni un cuarto de la transición
        rule.onNodeWithText("Raíz de ENTRENAR").assertDoesNotExist()
        rule.onNodeWithText("Contenido sessions").assertIsDisplayed()
    }

    private fun volver(reduce: Boolean) {
        montar(reduce)
        ir(Place(Tab.ENTRENAR, "sessions"))
        rule.mainClock.advanceTimeBy(Motion.MEDIUM + 100L)
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }  // el reloj parado no lo hace solo
        rule.mainClock.advanceTimeBy(Motion.SHORT.toLong())  // dos tercios de la transición, con el toque de por medio
        if (reduce) rule.onNodeWithText("Contenido sessions").assertDoesNotExist()
        else rule.onNodeWithText("Contenido sessions").assertIsDisplayed()  // sale deslizando
        rule.mainClock.advanceTimeBy(Motion.MEDIUM + 100L)
        rule.onNodeWithText("Contenido sessions").assertDoesNotExist()
        rule.onNodeWithText("Raíz de ENTRENAR").assertIsDisplayed()
    }

    @Test fun elBotonVolverSaleDeslizando() = volver(reduce = false)

    @Test fun elBotonVolverSaleDeGolpeConReducirMovimiento() = volver(reduce = true)

    @Test fun entrePestanasNuncaSeAnima() {
        montar(reduce = false)
        ir(Place(Tab.PERFIL, null))
        rule.mainClock.advanceTimeBy(Motion.PRESS.toLong())
        rule.onNodeWithText("Raíz de ENTRENAR").assertDoesNotExist()
        rule.onNodeWithText("Raíz de PERFIL").assertIsDisplayed()
    }

    @Test fun shownPageDaLaPaginaDeLaAnimacionYNoLaDeAhora() {
        val nav = Nav(Tab.ENTRENAR, mapOf(Tab.ENTRENAR to "library"))
        var dentro: String? = "sin leer"
        var fuera: String? = "sin leer"
        rule.setContent {
            CompositionLocalProvider(LocalShownPlace provides Place(Tab.ENTRENAR, null)) { dentro = nav.shownPage(Tab.ENTRENAR) }
            fuera = nav.shownPage(Tab.ENTRENAR)
        }
        assertEquals(null, dentro)  // la que se va enseña su raíz aunque Nav ya esté en «library»
        assertEquals("library", fuera)
    }
}
