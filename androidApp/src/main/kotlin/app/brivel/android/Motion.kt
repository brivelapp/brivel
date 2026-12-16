package app.brivel.android

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier

// Movimiento de Brivel (R4 P-07, docs/DISENO_PULSO.md «Movimiento»): los mismos tokens que web/src/styles.css y
// iosApp/Components.swift (enum Motion). Las transiciones del sistema (hojas, snackbar, atrás de la actividad) no se tocan:
// esto es solo lo propio, que en Android es el cambio de subpantalla. Ningún tiempo ni AnimatedContent fuera de este archivo
// (scripts/reglas.mjs, movimiento-suelto-android).
object Motion {
    const val PRESS = 100
    const val SHORT = 200
    const val MEDIUM = 300
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/** Quien manda en «reducir movimiento»; null = lo que diga el sistema. Las pruebas lo fijan. */
val LocalReduceMotion = compositionLocalOf<Boolean?> { null }

/**
 * «Reducir movimiento»: el único sitio donde se lee. Es «Quitar animaciones» de Ajustes › Accesibilidad (la escala de
 * duración de animaciones a 0), que `ValueAnimator.areAnimatorsEnabled()` refleja.
 */
@Composable
fun reduceMotion(): Boolean = LocalReduceMotion.current ?: !ValueAnimator.areAnimatorsEnabled()

/** Dónde se está: la pestaña y su subpantalla abierta (null: su raíz), como Nav. */
data class Place(val tab: Tab, val page: String?)

/** Lo que cambia la pantalla que enseña [Nav.shownPage]: dentro de una animación, la de su estado y no la de ahora. */
val LocalShownPlace = compositionLocalOf<Place?> { null }

/** La subpantalla de [tab] que debe pintar quien la llama: la de la animación en curso, o la actual. */
@Composable
fun Nav.shownPage(tab: Tab): String? {
    val shown = LocalShownPlace.current
    return if (shown != null && shown.tab == tab) shown.page else page(tab)  // su raíz es null: no se confunde con «sin animación»
}

/** Falso en la pantalla que se está yendo: su atrás ya no cuenta, o un gesto en plena transición cerraría dos veces. */
val LocalScreenActive = compositionLocalOf { true }

private fun Place.depth() = if (page == null) 0 else page.count { it == '/' } + 1

/**
 * El cambio de subpantalla: empuja un 10 % y funde en [Motion.MEDIUM] (hacia dentro desde la derecha; hacia atrás, al
 * revés). Entre pestañas no se anima (R4 §3.3) y con «reducir movimiento» tampoco. El gesto de atrás sigue al dedo en
 * [SubScreen] (PredictiveBackHandler); al soltar, esta transición termina lo que el dedo empezó.
 */
@Composable
fun Screens(place: Place, content: @Composable (Place) -> Unit) {
    val reduce = reduceMotion()
    val saved = rememberSaveableStateHolder()  // la raíz de cada pestaña guarda su desplazamiento (UX-R10a-002)
    AnimatedContent(place, modifier = Modifier.fillMaxSize(), transitionSpec = {
        if (reduce || initialState.tab != targetState.tab) EnterTransition.None togetherWith ExitTransition.None
        else {
            val sign = if (targetState.depth() >= initialState.depth()) 1 else -1
            val spec = tween<Float>(Motion.MEDIUM, easing = Motion.standard)
            (slideInHorizontally(tween(Motion.MEDIUM, easing = Motion.standard)) { sign * it / 10 } + fadeIn(spec)) togetherWith
                (slideOutHorizontally(tween(Motion.MEDIUM, easing = Motion.standard)) { -sign * it / 10 } + fadeOut(spec))
        }
    }, label = "pantallas") { shown ->
        // Una clave por pantalla: durante la transición están las dos a la vez y no pueden compartirla
        saved.SaveableStateProvider(shown.tab.name + (shown.page?.let { "/$it" } ?: "")) {
            CompositionLocalProvider(LocalShownPlace provides shown, LocalScreenActive provides (shown == place)) { content(shown) }
        }
    }
}
