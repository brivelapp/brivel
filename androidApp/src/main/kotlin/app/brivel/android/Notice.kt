package app.brivel.android

// El aviso común de Android (UX T2; decisión 1 del director del 2026-12-05, R4 P-01), como web/src/Notice.tsx: uno solo
// para todo lo que se dice tras una acción, abajo y por encima de lo pegado abajo (el SnackbarHost del Scaffold de Root).
// Dura 10 s con acción y 4 s sin ella, o lo que pida «Tiempo para actuar» de Accesibilidad; no se va mientras el foco
// (teclado o D-pad) esté dentro y, con TalkBack, el que lleva «Deshacer» no se va solo: lo cierra el siguiente (WCAG
// 2.2.1). El SnackbarHost de Material ya lo hace región viva (WCAG 4.1.3): TalkBack lee el texto y después la acción.

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Cuánto dura a la vista, sin el foco dentro, en milisegundos (como NOTICE_MS de la web). */
private const val WITH_ACTION_MS = 10_000L
private const val PLAIN_MS = 4_000L

/** Los avisos de la app: uno cada vez; el nuevo sustituye al anterior al momento, sin cola. */
class Notices(private val scope: CoroutineScope) {
    val state = SnackbarHostState()
    /**
     * Lo que el aviso sube para no tapar lo que está pegado abajo fuera del Scaffold de Root: la barra de acción de la
     * sesión de fuerza, que lo mide y lo pone aquí (R10w, conflicto 5; decisión 1 de Gabriel). 0: nada pegado abajo.
     */
    var liftedBy by mutableStateOf(0.dp)
    /** Hojas abiertas: cada una pinta su propio aviso (otra ventana, el del Scaffold quedaría debajo) y el raíz se aparta. */
    var sheets by mutableIntStateOf(0)
    private var shown: Job? = null

    /** Enseña `text` (null cierra el que haya) y, con `action` («Deshacer»), su botón, que llama a `onAction`. */
    fun show(text: String?, action: String? = null, onAction: () -> Unit = {}) {
        shown?.cancel()  // cancelar el anterior lo quita ya; dismiss() lo dejaría en cola detrás del nuevo
        if (text == null) return
        shown = scope.launch {
            // El tiempo lo cuenta Notice (se para con el foco dentro), no el SnackbarHost
            if (state.showSnackbar(text, action, duration = SnackbarDuration.Indefinite) == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

/** Los avisos de la app para quien se pinta en otra ventana (la hoja de abajo). */
val LocalNotices = staticCompositionLocalOf<Notices?> { null }

/**
 * [inSheet]: el de dentro de una hoja (la hoja de Material ya sube entera con el teclado); el del Scaffold raíz calla
 * mientras haya una abierta y, fuera de ellas, sube con el teclado él mismo.
 */
@Composable
fun NoticeHost(notices: Notices, inSheet: Boolean = false, modifier: Modifier = Modifier) {
    if (inSheet) SnackbarHost(notices.state, modifier) { Notice(it) }
    else if (notices.sheets == 0) SnackbarHost(notices.state, Modifier.padding(bottom = notices.liftedBy).imePadding()) { Notice(it) }
}

@Composable
private fun Notice(data: SnackbarData) {
    val action = data.visuals.actionLabel
    var focused by remember(data) { mutableStateOf(false) }  // no se guarda: el aviso tampoco sobrevive a girar
    val timeouts = LocalAccessibilityManager.current
    val context = LocalContext.current
    LaunchedEffect(data, focused) {
        // Con TalkBack o lo que explora al tacto, el que lleva acción espera a la acción siguiente
        val reader = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
        if (focused || (action != null && reader)) return@LaunchedEffect
        val ms = if (action != null) WITH_ACTION_MS else PLAIN_MS
        // Como SnackbarHost: lo alarga el «Tiempo para actuar» de Accesibilidad, si la persona lo tiene puesto
        delay(timeouts?.calculateRecommendedTimeoutMillis(ms, containsIcons = true, containsText = true, containsControls = action != null) ?: ms)
        data.dismiss()
    }
    // Al salir el foco, vuelve a contar el tiempo entero (la clave `focused` reinicia la espera)
    Snackbar(
        modifier = Modifier.padding(Space.group).onFocusChanged { focused = it.hasFocus },
        shape = RoundedCornerShape(Radius.inset),
        // Con letra muy grande, «Deshacer» al lado dejaba el texto en una columna de una palabra: debajo (como los widgets)
        actionOnNewLine = LocalDensity.current.fontScale >= 1.5f,
        action = action?.let { label ->
            {
                // «Deshacer» en inverseOk, negrita y subrayado: no solo por el color (R9)
                TextButton(onClick = data::performAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)) {
                    Text(label, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                }
            }
        },
    ) { Text(data.visuals.message) }
}
